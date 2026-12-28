FROM eclipse-temurin:17-jre-jammy

WORKDIR /app
COPY target/vlstream-camera-gateway.jar /app/vlstream-camera-gateway.jar

ENV SERVER_PORT=8095 \
    ISUP_LIB_DIR=/opt/isup-lib \
    DAHUA_LIB_DIR=/opt/dahua-lib \
    LD_LIBRARY_PATH=/opt/isup-lib:/opt/dahua-lib

EXPOSE 8095 7660 7661 7662 7663 7665 6011 9500

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/vlstream-camera-gateway.jar"]
