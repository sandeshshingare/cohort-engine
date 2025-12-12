package com.cred.cohort.admin.service;

import com.cred.cohort.common.exception.ValidationException;
import com.cred.cohort.common.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Rule Validation Service Tests")
class RuleValidationServiceTest {

    @Mock(lenient = true)
    private SchemaRegistryClient schemaRegistryClient;

    @InjectMocks
    private RuleValidationService ruleValidationService;

    private Rule validRule;

    @BeforeEach
    void setUp() {
        Window window = Window.builder()
                .type(WindowType.TUMBLING)
                .size(5)
                .unit(TimeUnit.MINUTES)
                .build();

        Condition condition = Condition.builder()
                .fn(AggregateFunc.COUNT)
                .op(CompareOp.GTE)
                .value(3.0)
                .build();

        EventGroup group = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(condition))
                .build();

        validRule = Rule.builder()
                .window(window)
                .groups(List.of(group))
                .build();

        // Default: all events and fields exist (lenient to avoid unnecessary stubbing errors)
        lenient().when(schemaRegistryClient.eventExists(anyString())).thenReturn(true);
        lenient().when(schemaRegistryClient.fieldExists(anyString(), anyString())).thenReturn(true);
        lenient().when(schemaRegistryClient.isNumericField(anyString(), anyString())).thenReturn(true);
    }

    @Test
    @DisplayName("validate - Should accept valid rule")
    void testValidate_ValidRule() {
        ruleValidationService.validate(validRule);

        verify(schemaRegistryClient).eventExists("bill_payment");
    }

    @Test
    @DisplayName("validate - Should reject null window")
    void testValidate_NullWindow() {
        Rule invalidRule = Rule.builder()
                .window(null)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.window") && 
                        e.getCode().equals("MISSING_WINDOW"));
                });
    }

    @Test
    @DisplayName("validate - Should reject null window type")
    void testValidate_NullWindowType() {
        Window invalidWindow = Window.builder()
                .type(null)
                .size(5)
                .unit(TimeUnit.MINUTES)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.window.type") && 
                        e.getCode().equals("INVALID_WINDOW_TYPE"));
                });
    }

    @Test
    @DisplayName("validate - Should reject zero window size")
    void testValidate_ZeroWindowSize() {
        Window invalidWindow = Window.builder()
                .type(WindowType.TUMBLING)
                .size(0)
                .unit(TimeUnit.MINUTES)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.window.size") && 
                        e.getCode().equals("INVALID_WINDOW_SIZE"));
                });
    }

    @Test
    @DisplayName("validate - Should reject negative window size")
    void testValidate_NegativeWindowSize() {
        Window invalidWindow = Window.builder()
                .type(WindowType.TUMBLING)
                .size(-1)
                .unit(TimeUnit.MINUTES)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("INVALID_WINDOW_SIZE"));
                });
    }

    @Test
    @DisplayName("validate - Should reject sliding window without slide")
    void testValidate_SlidingWindowWithoutSlide() {
        Window invalidWindow = Window.builder()
                .type(WindowType.SLIDING)
                .size(10)
                .unit(TimeUnit.MINUTES)
                .slide(null)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.window.slide") && 
                        e.getCode().equals("MISSING_SLIDE"));
                });
    }

    @Test
    @DisplayName("validate - Should reject slide exceeding window size")
    void testValidate_SlideExceedsWindow() {
        Window invalidWindow = Window.builder()
                .type(WindowType.SLIDING)
                .size(5)
                .unit(TimeUnit.MINUTES)
                .slide(10)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.window.slide") && 
                        e.getCode().equals("SLIDE_EXCEEDS_WINDOW"));
                });
    }

    @Test
    @DisplayName("validate - Should accept sliding window with valid slide")
    void testValidate_SlidingWindowWithValidSlide() {
        Window validWindow = Window.builder()
                .type(WindowType.SLIDING)
                .size(10)
                .unit(TimeUnit.MINUTES)
                .slide(5)
                .build();

        Rule validRuleWithSlide = Rule.builder()
                .window(validWindow)
                .groups(validRule.getGroups())
                .match(validRule.getMatch())
                .build();

        ruleValidationService.validate(validRuleWithSlide);
        verify(schemaRegistryClient).eventExists(anyString());
    }

    @Test
    @DisplayName("validate - Should reject empty groups")
    void testValidate_EmptyGroups() {
        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of())
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups") && 
                        e.getCode().equals("EMPTY_GROUPS"));
                });
    }

    @Test
    @DisplayName("validate - Should reject null groups")
    void testValidate_NullGroups() {
        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(null)
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("EMPTY_GROUPS"));
                });
    }

    @Test
    @DisplayName("validate - Should reject more than 10 groups")
    void testValidate_TooManyGroups() {
        List<EventGroup> manyGroups = List.of(
                createEventGroup("event1"),
                createEventGroup("event2"),
                createEventGroup("event3"),
                createEventGroup("event4"),
                createEventGroup("event5"),
                createEventGroup("event6"),
                createEventGroup("event7"),
                createEventGroup("event8"),
                createEventGroup("event9"),
                createEventGroup("event10"),
                createEventGroup("event11")
        );

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(manyGroups)
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups") && 
                        e.getCode().equals("TOO_MANY_GROUPS"));
                });
    }

    @Test
    @DisplayName("validate - Should accept exactly 10 groups")
    void testValidate_MaxGroups() {
        List<EventGroup> maxGroups = List.of(
                createEventGroup("event1"),
                createEventGroup("event2"),
                createEventGroup("event3"),
                createEventGroup("event4"),
                createEventGroup("event5"),
                createEventGroup("event6"),
                createEventGroup("event7"),
                createEventGroup("event8"),
                createEventGroup("event9"),
                createEventGroup("event10")
        );

        Rule validRuleWithMaxGroups = Rule.builder()
                .window(validRule.getWindow())
                .groups(maxGroups)
                .match(validRule.getMatch())
                .build();

        ruleValidationService.validate(validRuleWithMaxGroups);
        verify(schemaRegistryClient, times(10)).eventExists(anyString());
    }

    @Test
    @DisplayName("validate - Should reject group with null event")
    void testValidate_NullEvent() {
        EventGroup invalidGroup = EventGroup.builder()
                .event(null)
                .having(List.of(createCondition()))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].event") && 
                        e.getCode().equals("MISSING_EVENT"));
                });
    }

    @Test
    @DisplayName("validate - Should reject group with blank event")
    void testValidate_BlankEvent() {
        EventGroup invalidGroup = EventGroup.builder()
                .event("   ")
                .having(List.of(createCondition()))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("MISSING_EVENT"));
                });
    }

    @Test
    @DisplayName("validate - Should reject unknown event")
    void testValidate_UnknownEvent() {
        when(schemaRegistryClient.eventExists("unknown_event")).thenReturn(false);

        EventGroup invalidGroup = EventGroup.builder()
                .event("unknown_event")
                .having(List.of(createCondition()))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].event") && 
                        e.getCode().equals("UNKNOWN_EVENT"));
                });
    }

    @Test
    @DisplayName("validate - Should reject unknown filter field")
    void testValidate_UnknownFilterField() {
        when(schemaRegistryClient.fieldExists("bill_payment", "unknown_field")).thenReturn(false);

        Filter filter = Filter.builder()
                .field("unknown_field")
                .op(FilterOp.EQ)
                .value("test")
                .build();

        EventGroup group = EventGroup.builder()
                .event("bill_payment")
                .filter(List.of(filter))
                .having(List.of(createCondition()))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(group))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].filter[0].field") && 
                        e.getCode().equals("UNKNOWN_FIELD"));
                });
    }

    @Test
    @DisplayName("validate - Should reject empty having conditions")
    void testValidate_EmptyHaving() {
        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of())
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].having") && 
                        e.getCode().equals("EMPTY_HAVING"));
                });
    }

    @Test
    @DisplayName("validate - Should reject null having conditions")
    void testValidate_NullHaving() {
        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(null)
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("EMPTY_HAVING"));
                });
    }

    @Test
    @DisplayName("validate - Should reject more than 5 having conditions per group")
    void testValidate_TooManyConditions() {
        List<Condition> manyConditions = List.of(
                createCondition(),
                createCondition(),
                createCondition(),
                createCondition(),
                createCondition(),
                createCondition()
        );

        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(manyConditions)
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].having") && 
                        e.getCode().equals("TOO_MANY_CONDITIONS"));
                });
    }

    @Test
    @DisplayName("validate - Should accept exactly 5 having conditions")
    void testValidate_MaxConditions() {
        List<Condition> maxConditions = List.of(
                createCondition(),
                createCondition(),
                createCondition(),
                createCondition(),
                createCondition()
        );

        EventGroup validGroup = EventGroup.builder()
                .event("bill_payment")
                .having(maxConditions)
                .build();

        Rule validRuleWithMaxConditions = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(validGroup))
                .match(validRule.getMatch())
                .build();

        ruleValidationService.validate(validRuleWithMaxConditions);
        verify(schemaRegistryClient).eventExists("bill_payment");
    }

    @Test
    @DisplayName("validate - Should reject SUM without field")
    void testValidate_SUMWithoutField() {
        Condition invalidCondition = Condition.builder()
                .fn(AggregateFunc.SUM)
                .field(null)
                .op(CompareOp.GTE)
                .value(100.0)
                .build();

        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(invalidCondition))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].having[0].field") && 
                        e.getCode().equals("MISSING_FIELD"));
                });
    }

    @Test
    @DisplayName("validate - Should reject AVG without field")
    void testValidate_AVGWithoutField() {
        Condition invalidCondition = Condition.builder()
                .fn(AggregateFunc.AVG)
                .field(null)
                .op(CompareOp.GTE)
                .value(50.0)
                .build();

        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(invalidCondition))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("MISSING_FIELD"));
                });
    }

    @Test
    @DisplayName("validate - Should accept COUNT without field")
    void testValidate_COUNTWithoutField() {
        Condition validCondition = Condition.builder()
                .fn(AggregateFunc.COUNT)
                .field(null)
                .op(CompareOp.GTE)
                .value(3.0)
                .build();

        EventGroup validGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(validCondition))
                .build();

        Rule validRuleWithCount = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(validGroup))
                .match(validRule.getMatch())
                .build();

        ruleValidationService.validate(validRuleWithCount);
        verify(schemaRegistryClient).eventExists("bill_payment");
    }

    @Test
    @DisplayName("validate - Should reject non-numeric field for SUM")
    void testValidate_NonNumericFieldForSUM() {
        when(schemaRegistryClient.isNumericField("bill_payment", "status")).thenReturn(false);

        Condition invalidCondition = Condition.builder()
                .fn(AggregateFunc.SUM)
                .field("status")
                .op(CompareOp.GTE)
                .value(100.0)
                .build();

        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(invalidCondition))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getField().equals("rule.groups[0].having[0].field") && 
                        e.getCode().equals("TYPE_MISMATCH"));
                });
    }

    @Test
    @DisplayName("validate - Should reject unknown field in condition")
    void testValidate_UnknownFieldInCondition() {
        when(schemaRegistryClient.fieldExists("bill_payment", "unknown_field")).thenReturn(false);

        Condition invalidCondition = Condition.builder()
                .fn(AggregateFunc.SUM)
                .field("unknown_field")
                .op(CompareOp.GTE)
                .value(100.0)
                .build();

        EventGroup invalidGroup = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(invalidCondition))
                .build();

        Rule invalidRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(invalidGroup))
                .match(validRule.getMatch())
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors()).anyMatch(e -> 
                        e.getCode().equals("UNKNOWN_FIELD"));
                });
    }

    @Test
    @DisplayName("validate - Should validate multiple groups")
    void testValidate_MultipleGroups() {
        EventGroup group1 = EventGroup.builder()
                .event("bill_payment")
                .having(List.of(createCondition()))
                .build();

        EventGroup group2 = EventGroup.builder()
                .event("reward_redemption")
                .having(List.of(createCondition()))
                .build();

        Rule multiGroupRule = Rule.builder()
                .window(validRule.getWindow())
                .groups(List.of(group1, group2))
                .match(validRule.getMatch())
                .build();

        ruleValidationService.validate(multiGroupRule);

        verify(schemaRegistryClient).eventExists("bill_payment");
        verify(schemaRegistryClient).eventExists("reward_redemption");
    }

    @Test
    @DisplayName("validate - Should accumulate multiple validation errors")
    void testValidate_MultipleErrors() {
        Window invalidWindow = Window.builder()
                .type(null)
                .size(0)
                .unit(TimeUnit.MINUTES)
                .build();

        EventGroup invalidGroup = EventGroup.builder()
                .event(null)
                .having(null)
                .build();

        Rule invalidRule = Rule.builder()
                .window(invalidWindow)
                .groups(List.of(invalidGroup))
                .build();

        assertThatThrownBy(() -> ruleValidationService.validate(invalidRule))
                .isInstanceOf(ValidationException.class)
                .satisfies(ex -> {
                    ValidationException ve = (ValidationException) ex;
                    assertThat(ve.getFieldErrors().size()).isGreaterThan(1);
                });
    }

    // Helper methods
    private EventGroup createEventGroup(String eventName) {
        return EventGroup.builder()
                .event(eventName)
                .having(List.of(createCondition()))
                .build();
    }

    private Condition createCondition() {
        return Condition.builder()
                .fn(AggregateFunc.COUNT)
                .op(CompareOp.GTE)
                .value(1.0)
                .build();
    }
}

