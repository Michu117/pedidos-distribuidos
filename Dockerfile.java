# Una sola imagen para todos los servicios Java. MODULO es la carpeta dentro de servicios/.
# La etapa de compilacion no usa MODULO, asi que Docker la hace una vez para todos los servicios.
FROM maven:3.9-eclipse-temurin-21 AS compilar
WORKDIR /src
COPY pom.xml .
COPY comun comun
COPY reloj reloj
COPY exclusion exclusion
COPY eleccion eleccion
COPY servicios servicios
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -T1C package -DskipTests

FROM eclipse-temurin:21-jre-alpine
ARG MODULO
WORKDIR /app
COPY --from=compilar /src/servicios/${MODULO}/target/app.jar app.jar
USER nobody
HEALTHCHECK --interval=5s --timeout=4s --start-period=60s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/health || exit 1
ENTRYPOINT ["java", "-Xmx256m", "-jar", "app.jar"]
