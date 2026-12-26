# Source this in Git Bash before building:  . scripts/env.sh
# Everything (JDK, Android SDK, Gradle cache, emulators) stays inside tools/.
_U="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="$(cygpath -m "$_U" 2>/dev/null || echo "$_U")"
export JAVA_HOME="$ROOT/tools/jdk/21"
export ANDROID_HOME="$ROOT/tools/android-sdk"
export ANDROID_USER_HOME="$ROOT/tools/android-user"
export ANDROID_AVD_HOME="$ROOT/tools/android-user/avd"
export GRADLE_USER_HOME="$ROOT/tools/gradle-home"
export PATH="$_U/tools/jdk/21/bin:$_U/tools/android-sdk/platform-tools:$_U/tools/android-sdk/emulator:$PATH"
