# What the recorders share: `$java` (through tools/java, which keeps the machine's memory), the server's
# classes in `$cp`, and `$work` for compiled ones.
here=$(cd "$(dirname "$0")" && pwd)
java="$here/../../../tools/java"
cp=$(cat "${CLASSPATH_FILE:-/tmp/mc-oracle/classpath.txt}")
work=${XDG_CACHE_HOME:-$HOME/.cache}/bmc-ws/mcstruct-classes
mkdir -p "$work"
# compile NAME...: those whose class is older than its source
compile() {
    for name in "$@"; do
        [ "$work/$name.class" -nt "$here/$name.java" ] || { (cd "$here" && "$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$work:$cp" -d "$work" $(printf '%s.java ' "$@")); return; }
    done
}
