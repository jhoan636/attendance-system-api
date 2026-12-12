# Imagen de producción de la API. Railway la usa automáticamente al estar en la raíz del repo
# (sustituye al builder Railpack). Java 21 fijado; el pom compila con --release 17.

# ---------- Compilación ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src

COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src

# Las pruebas corren fuera de la imagen (./mvnw test); aquí solo se empaqueta.
# El jar se extrae (aplicación + lib/): arranca ~30 % más rápido que el jar anidado.
# Un solo paso de Maven: en frío es más rápido que resolver antes las dependencias aparte
# (medido: 110 s frente a 203 s), y el build de Railway tiene un tope de 10 minutos.
RUN chmod +x mvnw \
 && ./mvnw -q -B -DskipTests package \
 && cp target/attendance-*.jar target/app.jar \
 && java -Djarmode=tools -jar target/app.jar extract --destination /app

# ---------- Ejecución ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /app/lib lib
COPY --from=build /app/app.jar app.jar

# Valores por defecto de la JVM, pensados para un contenedor de 0,5 GB y 1 vCPU
# (Anexo A de docs/auditoria/costos-rendimiento.md). Se pueden cambiar sin reconstruir
# definiendo JAVA_TOOL_OPTIONS en el panel de Railway.
ENV JAVA_TOOL_OPTIONS="-XX:+UseSerialGC -Xms32m -Xmx160m -Xss512k -XX:ReservedCodeCacheSize=64m -XX:MaxMetaspaceSize=160m -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError"

# Usuario sin privilegios.
USER 1000:1000

# La aplicación escucha en $PORT (Railway lo inyecta); 8080 si no está definido.
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
