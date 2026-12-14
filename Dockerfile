FROM eclipse-temurin:25-jdk-noble@sha256:e1a6ad3d4280bd8c0e501c240b51c85534caf2322a2ae9156fc64ed263f3892f AS project
WORKDIR /workspace

COPY --chmod=0755 gradlew ./
COPY gradle/wrapper/ gradle/wrapper/
COPY build.gradle settings.gradle gradle.properties ./
COPY src/ src/

RUN echo '423cb469ccc0ecc31f0e4e1c309976198ccb734cdcbb7029d4bda0f18f57e8d9  gradle/wrapper/gradle-wrapper.jar' | sha256sum -c -

FROM project AS resolve
RUN --mount=type=cache,id=vroomkit-gradle,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon --console=plain --write-locks build dependencies --configuration runtimeClasspath

FROM scratch AS locks
COPY --from=resolve /workspace/gradle.lockfile /

FROM project AS build
COPY gradle.lockfile ./
RUN --mount=type=cache,id=vroomkit-gradle,target=/root/.gradle,sharing=locked <<'SH'
set -eu
java -version
./gradlew --version
./gradlew --no-daemon --console=plain clean build

version=$(sed -n 's/^mod_version=//p' gradle.properties)
artifact="VroomKit-$version.jar"
jar tf "build/libs/$artifact" > /tmp/entries
grep -Fx 'VroomKit/VroomKitMod.class' /tmp/entries
grep -Fx 'META-INF/neoforge.mods.toml' /tmp/entries
mkdir /out
cp "build/libs/$artifact" /out/
cd /out
sha256sum "$artifact" > SHA256SUMS
cat SHA256SUMS
SH

FROM scratch AS artifacts
COPY --from=build /out/ /
