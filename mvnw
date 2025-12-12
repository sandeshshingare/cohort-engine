#!/bin/sh
# Maven Wrapper Script
# Downloads and runs Maven if not already installed

set -e

MAVEN_WRAPPER_JAR=".mvn/wrapper/maven-wrapper.jar"
MAVEN_WRAPPER_PROPERTIES=".mvn/wrapper/maven-wrapper.properties"

if [ ! -f "$MAVEN_WRAPPER_PROPERTIES" ]; then
    echo "Maven wrapper properties not found"
    exit 1
fi

# Read distribution URL
DIST_URL=$(grep "distributionUrl" "$MAVEN_WRAPPER_PROPERTIES" | cut -d'=' -f2-)
WRAPPER_URL=$(grep "wrapperUrl" "$MAVEN_WRAPPER_PROPERTIES" | cut -d'=' -f2-)

MAVEN_HOME="${HOME}/.m2/wrapper/dists/apache-maven-3.9.6"

if [ ! -d "$MAVEN_HOME" ]; then
    echo "Downloading Maven..."
    mkdir -p "${HOME}/.m2/wrapper/dists"
    curl -sL "$DIST_URL" -o "/tmp/maven.zip"
    unzip -q "/tmp/maven.zip" -d "${HOME}/.m2/wrapper/dists"
    rm "/tmp/maven.zip"
fi

exec "$MAVEN_HOME/bin/mvn" "$@"

