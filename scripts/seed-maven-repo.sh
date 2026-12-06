#!/usr/bin/env bash
# Run ONCE on a machine with access to an approved Maven repository / mirror. It fills ./m2-seed with the plugins the
# validation build needs and any dependencies you list in seed-deps.txt (one groupId:artifactId:version per line).
# The worker then runs Maven fully offline against that directory.
set -euo pipefail
OUT="${1:-m2-seed}"
COMPILER_PLUGIN="${COMPILER_PLUGIN:-3.13.0}"
mkdir -p "$OUT" && TMP="$(mktemp -d)"
cat > "$TMP/pom.xml" <<POM
<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>
<groupId>seed</groupId><artifactId>seed</artifactId><version>1</version>
<build><plugins><plugin><artifactId>maven-compiler-plugin</artifactId><version>${COMPILER_PLUGIN}</version></plugin></plugins></build></project>
POM
mkdir -p "$TMP/src/main/java" && echo 'class S {}' > "$TMP/src/main/java/S.java"
mvn -B -q -f "$TMP/pom.xml" -Dmaven.repo.local="$(realpath "$OUT")" compile
if [ -f seed-deps.txt ]; then
  # lines: groupId:artifactId:version[:pom]   (add :pom for parents, e.g. org.springframework.boot:spring-boot-starter-parent:3.3.5:pom)
  while IFS=: read -r g a v p; do
    [ -z "${g:-}" ] && continue
    mvn -B -q dependency:get -Dartifact="$g:$a:$v${p:+:$p}" -Dmaven.repo.local="$(realpath "$OUT")"
  done < seed-deps.txt
fi
echo "Seeded $OUT"
