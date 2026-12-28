# One recipe for all our Java services. SERVICE says which one to build:
#   docker build --build-arg SERVICE=order-service -t order-service .

# Stage 1, the kitchen: it has the full JDK and Maven. Nothing here ends up in the final image unless we copy it.
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY . .
ARG SERVICE
# -am also builds what the service needs: our shopstream-events module.
# The tests are skipped because they need Docker themselves. CI runs them before it builds images.
# The cache mount keeps downloaded libraries between builds, outside the image. locked: one build uses it at a time.
RUN --mount=type=cache,sharing=locked,target=/root/.m2 \
    sh ./mvnw -B -ntp -pl "${SERVICE:?pass --build-arg SERVICE=order-service}" -am package -Dmaven.test.skip=true \
    && cp "$SERVICE"/target/*.jar /app.jar

# Stage 2, the lunch box: only what is needed to run, so no source code, Maven or compiler.
FROM eclipse-temurin:21-jre-alpine
# Links the image to our repository on GitHub
LABEL org.opencontainers.image.source=https://github.com/vs-29/ShopStream
RUN adduser -S -u 10001 app
WORKDIR /app
COPY --from=build /app.jar app.jar
USER app
ENTRYPOINT ["java", "-jar", "app.jar"]
