# A test SillHost and a check helper, shared by e2e.sh and device-check.sh. TEST ONLY.
# The caller sets $root (the repository), $work (a temporary folder) and host_pid="" before
# sourcing, builds SillHost, and kills $host_pid in its EXIT trap.
#
# The host is a test host only: --synthetic (a test pattern, never this Mac's screen), loopback
# only, the software encoder, no router, its own identity in a temporary folder, its input logged
# and never posted. It never touches Sill.app.
printf '0 756 474\n' > "$work/pointer.path"

# start_host NAME [flags…]: a fresh test host; sets host_pid, home_port, remote_port, code and link.
start_host() {
    local name="$1"
    shift
    local flags=" $* "
    # The identity folder is the host's own name's, or an existing one (HOST_DIR, kept across runs: look.sh --paired) to keep its identity and trust list.
    local dir="${HOST_DIR:-$work/$name}"
    [ -d "$dir" ] || mkdir -m 700 "$dir"
    SILL_TEST_LOOPBACK=1 SILL_TEST_SOFTWARE_ENCODER=1 SILL_TEST_NO_ROUTER=1 SILL_TEST_NO_SCREEN=1 SILL_TEST_INPUT_LOG=1 \
        SILL_TEST_POINTER_PATH="$work/pointer.path" SILL_TEST_REMOTE_DIR="$dir" \
        "$root/.build/release/SillHost" --synthetic --pairing "$@" > "$work/$name.log" 2>&1 &
    host_pid=$!
    for _ in $(seq 1 60); do
        if grep -q 'Pair with' "$work/$name.log"; then break; fi
        sleep 0.25
    done
    grep -q 'Pair with' "$work/$name.log" || { echo "FAIL: the host printed no code"; cat "$work/$name.log"; exit 1; }
    code="$(grep -o 'Pair with [0-9 ]*[0-9]' "$work/$name.log" | head -1 | sed 's/Pair with //; s/ //g' || true)"
    link="$(grep -o 'sill://pair?[^ ]*' "$work/$name.log" | head -1 || true)"
    remote_port="$(grep -o 'Remote access: listening on port [0-9]*' "$work/$name.log" | grep -o '[0-9]*$' || true)"
    home_port="$(lsof -nP -a -p "$host_pid" -iTCP -sTCP:LISTEN | awk 'NR>1 {sub(/.*:/, "", $9); print $9}' | grep -vx "${remote_port:-none}" | head -1 || true)"
    local problem=""
    [ -n "$code" ] || problem="no pairing code"
    [ -n "$home_port" ] || problem="no home door port"
    if [[ "$flags" == *" --remote "* ]]; then
        [ -n "$remote_port" ] || problem="no remote door port"
        [ -n "$link" ] || problem="no pairing link"
    fi
    if [ -n "$problem" ]; then echo "FAIL: host $name: $problem"; cat "$work/$name.log"; exit 1; fi
    echo "  host $name: home door $home_port${remote_port:+, remote door $remote_port}"
}

# one_time_password NAME: the newest one-time password host NAME printed ("One-time password: K7M2‑X9PQ"),
# waiting up to 5 s for the first. The CLI folds the non-breaking hyphen away.
one_time_password() {
    local log="$work/$1.log"
    for _ in $(seq 1 20); do
        if grep -q 'One-time password: ' "$log"; then break; fi
        sleep 0.25
    done
    grep -o 'One-time password: [^ ]*' "$log" | tail -1 | sed 's/One-time password: //'
}

stop_host() {
    kill "$host_pid"
    wait "$host_pid" 2>/dev/null || true
    host_pid=""
}

check() {
    if grep -q "$2" "$1"; then
        echo "  ok: $3"
    else
        echo "FAIL: $3"
        echo "--- $1"
        cat "$1"
        exit 1
    fi
}
