package com.cred.cohort.flink.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Fetches Avro schemas from Confluent Schema Registry.
 * Caches schemas to avoid repeated network calls.
 */
@Slf4j
public class SchemaRegistryService {

    private final String schemaRegistryUrl;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final Map<String, EventSchema> schemaCache = new ConcurrentHashMap<>();

    public SchemaRegistryService(String schemaRegistryUrl) {
        this.schemaRegistryUrl = schemaRegistryUrl;
        
        // Configure connection pool for OkHttpClient
        okhttp3.ConnectionPool connectionPool = new okhttp3.ConnectionPool(
            50, // maxIdleConnections
            5, TimeUnit.MINUTES // keepAliveDuration
        );
        
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .connectionPool(connectionPool)
                .retryOnConnectionFailure(true)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Get schema for an event type.
     * Subject name convention: {topic-name}-value
     */
    public EventSchema getSchema(String eventType) {
        String subject = toSubjectName(eventType);
        
        return schemaCache.computeIfAbsent(subject, s -> {
            try {
                return fetchSchemaFromRegistry(s);
            } catch (Exception e) {
                log.warn("Failed to fetch schema for {}, using fallback", s, e);
                return createFallbackSchema(eventType);
            }
        });
    }

    private EventSchema fetchSchemaFromRegistry(String subject) throws IOException {
        // Get latest version
        String url = schemaRegistryUrl + "/subjects/" + subject + "/versions/latest";
        log.info("Fetching schema from: {}", url);

        Request request = new Request.Builder()
                .url(url)
                .get()
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Schema not found: " + response.code());
            }

            String body = response.body().string();
            JsonNode root = objectMapper.readTree(body);
            
            String schemaStr = root.get("schema").asText();
            JsonNode schemaJson = objectMapper.readTree(schemaStr);
            
            return parseAvroSchema(schemaJson);
        }
    }

    private EventSchema parseAvroSchema(JsonNode schemaJson) {
        List<EventSchema.Field> fields = new ArrayList<>();
        
        JsonNode fieldsNode = schemaJson.get("fields");
        if (fieldsNode != null && fieldsNode.isArray()) {
            for (JsonNode fieldNode : fieldsNode) {
                String name = fieldNode.get("name").asText();
                String flinkType = avroTypeToFlinkType(fieldNode.get("type"));
                fields.add(new EventSchema.Field(name, flinkType));
            }
        }

        String name = schemaJson.has("name") ? schemaJson.get("name").asText() : "unknown";
        return new EventSchema(name, fields);
    }

    private String avroTypeToFlinkType(JsonNode typeNode) {
        if (typeNode.isTextual()) {
            return mapPrimitiveType(typeNode.asText());
        }
        
        if (typeNode.isObject()) {
            // Logical type (e.g., decimal, timestamp-millis)
            String type = typeNode.has("type") ? typeNode.get("type").asText() : "";
            String logicalType = typeNode.has("logicalType") ? typeNode.get("logicalType").asText() : "";
            
            if ("timestamp-millis".equals(logicalType) || "timestamp-micros".equals(logicalType)) {
                return "TIMESTAMP(3)";
            }
            if ("decimal".equals(logicalType)) {
                int precision = typeNode.has("precision") ? typeNode.get("precision").asInt() : 15;
                int scale = typeNode.has("scale") ? typeNode.get("scale").asInt() : 2;
                return String.format("DECIMAL(%d, %d)", precision, scale);
            }
            if ("date".equals(logicalType)) {
                return "DATE";
            }
            if ("time-millis".equals(logicalType) || "time-micros".equals(logicalType)) {
                return "TIME";
            }
            
            return mapPrimitiveType(type);
        }
        
        if (typeNode.isArray()) {
            // Union type (e.g., ["null", "string"])
            for (JsonNode unionType : typeNode) {
                if (!unionType.isTextual() || !"null".equals(unionType.asText())) {
                    return avroTypeToFlinkType(unionType);
                }
            }
        }
        
        return "STRING"; // Default fallback
    }

    private String mapPrimitiveType(String avroType) {
        return switch (avroType.toLowerCase()) {
            case "string" -> "STRING";
            case "int" -> "INT";
            case "long" -> "BIGINT";
            case "float" -> "FLOAT";
            case "double" -> "DOUBLE";
            case "boolean" -> "BOOLEAN";
            case "bytes" -> "BYTES";
            default -> "STRING";
        };
    }

    private String toSubjectName(String eventType) {
        // Convention: topic-name + "-value"
        String topic = eventType.toLowerCase().replace("_", "-");
        return topic + "-value";
    }

    /**
     * Fallback schema with common base fields when registry is unavailable.
     */
    private EventSchema createFallbackSchema(String eventType) {
        log.warn("Using fallback schema for event type: {}", eventType);
        
        List<EventSchema.Field> fields = new ArrayList<>();
        fields.add(new EventSchema.Field("event_id", "STRING"));
        fields.add(new EventSchema.Field("user_id", "STRING"));
        fields.add(new EventSchema.Field("event_time", "TIMESTAMP(3)"));
        
        // Add common fields based on event type pattern
        String normalized = eventType.toLowerCase();
        
        if (normalized.contains("payment") || normalized.contains("bill")) {
            fields.add(new EventSchema.Field("amount", "DECIMAL(15, 2)"));
            fields.add(new EventSchema.Field("status", "STRING"));
            fields.add(new EventSchema.Field("biller_id", "STRING"));
            fields.add(new EventSchema.Field("biller_category", "STRING"));
            fields.add(new EventSchema.Field("payment_method", "STRING"));
        } else if (normalized.contains("reward") || normalized.contains("redemption")) {
            fields.add(new EventSchema.Field("reward_type", "STRING"));
            fields.add(new EventSchema.Field("coins_spent", "INT"));
            fields.add(new EventSchema.Field("reward_value", "INT"));
            fields.add(new EventSchema.Field("partner", "STRING"));
        } else if (normalized.contains("referral")) {
            fields.add(new EventSchema.Field("referred_user_id", "STRING"));
            fields.add(new EventSchema.Field("status", "STRING"));
            fields.add(new EventSchema.Field("bonus_coins", "INT"));
        } else if (normalized.contains("game")) {
            fields.add(new EventSchema.Field("game_type", "STRING"));
            fields.add(new EventSchema.Field("game_id", "STRING"));
            fields.add(new EventSchema.Field("result", "STRING"));
            fields.add(new EventSchema.Field("coins_won", "INT"));
            fields.add(new EventSchema.Field("jackpot_id", "STRING"));
        }
        
        return new EventSchema(eventType, fields);
    }

    /**
     * Clear schema cache (useful for testing or schema updates).
     */
    public void clearCache() {
        schemaCache.clear();
    }
}

