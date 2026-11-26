#!/usr/bin/env bash
# Read-only F-Droid reproducible-build audit. Never runs Gradle, never touches the network,
# never writes files. Prints PASS|FAIL|WARN <check> - <evidence>; exits 1 if any check FAILs.

cd "$(dirname "$0")/.." || exit 2
fail=0

check() {
    local result=$1 name=$2
    shift 2
    printf '%s %s - %s\n' "$result" "$name" "$*"
    [ "$result" = FAIL ] && fail=1
    return 0
}

# 1. Wrapper pinned to one immutable Gradle release over HTTPS.
props=gradle/wrapper/gradle-wrapper.properties
if [ -f "$props" ]; then
    url=$(sed -n 's/^distributionUrl=//p' "$props" | tail -n1 | sed 's/\\//g')
    ver=$(printf '%s' "$url" | grep -oE '/gradle-[0-9]+(\.[0-9]+)+-(bin|all)\.zip$' \
        | sed -E 's#^/gradle-##; s#-(bin|all)\.zip$##')
    if printf '%s' "$url" | grep -q '^https://' && [ -n "$ver" ]; then
        check PASS wrapper "distributionUrl=$url (fixed Gradle $ver, https)"
    else
        check FAIL wrapper "distributionUrl=$url (need https and gradle-<fixed version>-bin|all.zip)"
    fi
else
    check FAIL wrapper "missing gradle/wrapper/gradle-wrapper.properties"
fi

# 2. Every module locks its resolved dependency graph in a committed lockfile.
blocks=$(grep -rl --include='*.gradle.kts' 'dependencyLocking' . 2>/dev/null | grep -v '/build/' | wc -l | tr -d ' ')
mods=""
for m in app benchmark baselineprofile; do
    if git ls-files --error-unmatch "$m/gradle.lockfile" >/dev/null 2>&1; then
        mods="$mods $m"
    else
        mods="$mods $m(UNTRACKED)"
    fi
done
case "$mods" in
    *UNTRACKED*) check FAIL dependency-locking "$blocks dependencyLocking block(s); lockfiles:$mods" ;;
    *) check PASS dependency-locking "$blocks dependencyLocking block(s); lockfiles:$mods" ;;
esac

# 3. Checksum verification metadata committed.
md=gradle/verification-metadata.xml
if [ -f "$md" ]; then
    n=$(grep -c 'sha256 ' "$md")
    if [ "$n" -gt 0 ]; then
        check PASS dependency-verification "gradle/verification-metadata.xml with $n sha256 checksum entries"
    else
        check FAIL dependency-verification "gradle/verification-metadata.xml has no sha256 entries"
    fi
else
    check FAIL dependency-verification "missing gradle/verification-metadata.xml"
fi

# 4. No floating versions anywhere a dependency version can be declared.
hits=""
for f in gradle/libs.versions.toml build.gradle.kts settings.gradle.kts \
         app/build.gradle.kts benchmark/build.gradle.kts baselineprofile/build.gradle.kts; do
    [ -f "$f" ] || continue
    h=$(grep -nE 'latest\.release|latest\.integration|-SNAPSHOT|"[^"]*\+"' "$f" || true)
    [ -n "$h" ] && hits="$hits $(printf '%s' "$h" | tr '\n' ' ')"
done
if [ -n "$hits" ]; then
    check FAIL no-dynamic-versions "$hits"
else
    check PASS no-dynamic-versions "no latest.release/latest.integration/+/-SNAPSHOT in version declarations"
fi

# 5. Tracked binaries. The Gradle wrapper jar is the one F-Droid itself ships and accepts.
bins=$(git ls-files | grep -iE '\.(jar|aar|so|apk|aab|task|onnx|tflite)$' || true)
unexpected=$(printf '%s\n' "$bins" | grep -v '^$' | grep -vx 'gradle/wrapper/gradle-wrapper.jar' || true)
if [ -n "$unexpected" ]; then
    check FAIL no-committed-binaries "$(printf '%s' "$unexpected" | tr '\n' ' ')"
elif [ -n "$bins" ]; then
    check PASS no-committed-binaries "only gradle/wrapper/gradle-wrapper.jar (F-Droid accepts it)"
else
    check PASS no-committed-binaries "no tracked .jar/.aar/.so/.apk/.aab/.task/.onnx/.tflite files"
fi

# 6. Build scripts must not embed timestamps or absolute machine paths.
hits=$(git ls-files | grep -E '(^|/)(build|settings)\.gradle\.kts$' | while read -r f; do
    grep -nE 'new Date\(|System\.currentTimeMillis|C:\\|/home/|C:/Users/' "$f" 2>/dev/null \
        | sed "s#^#$f:#"
done || true)
if [ -n "$hits" ]; then
    check FAIL no-machine-paths "$(printf '%s' "$hits" | tr '\n' ' ')"
else
    check PASS no-machine-paths "no new Date(/currentTimeMillis/absolute host paths in build scripts"
fi

# 7. Release key material must stay out of the repo.
app=app/build.gradle.kts
src=""
grep -q 'keystore\.properties' "$app" 2>/dev/null && src="$src local keystore.properties"
grep -q 'key\.properties' "$app" 2>/dev/null && src="$src local key.properties"
grep -q 'System\.getenv' "$app" 2>/dev/null && src="$src environment variables"
secrets=$(git ls-files | grep -iE '(^|/)(keystore|key)\.properties$|\.(jks|keystore)$|^keystore/' || true)
if [ -z "$src" ]; then
    check WARN signing "no local/env signing source found in app/build.gradle.kts; release signing unknown"
elif [ -n "$secrets" ]; then
    check FAIL signing "release signing material is tracked: $(printf '%s' "$secrets" | tr '\n' ' ')"
else
    check PASS signing "release key read from${src}; no keystore/secret files tracked (unsigned when absent)"
fi

exit "$fail"
