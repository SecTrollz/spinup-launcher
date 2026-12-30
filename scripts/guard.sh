#!/system/bin/sh
# Spinup guard: stops apps you are not using. Runs on the phone with ADB (shell) rights.
#
#   adb push scripts/guard.sh /data/local/tmp/
#   adb shell sh /data/local/tmp/guard.sh preview | start | status | stop
#
# An app counts as used while it is on screen. About two minutes after it leaves
# the screen (or the screen turns off) it is force-stopped. Guarded apps also get
# battery "Restricted", and Data Saver is turned on. Start it again after a reboot.
# Every action is logged. "stop" puts the previous settings back.

STATE=${STATE:-/data/local/tmp/spinup-guard}
IDLE=${IDLE:-105}   # seconds off screen; with TICK this stays within two minutes
TICK=${TICK:-15}
SELF=$(cd "$(dirname "$0")" && pwd)/$(basename "$0")

log() {
    echo "$(date '+%F %T') $*" >> "$STATE/guard.log"
    # keep the log small
    if [ "$(wc -l < "$STATE/guard.log")" -gt 2000 ]; then
        tail -n 1000 "$STATE/guard.log" > "$STATE/log.tmp" && mv "$STATE/log.tmp" "$STATE/guard.log"
    fi
}

packages_in() { sed -n 's/^ *\([A-Za-z0-9_.]*\)\/.*/\1/p'; }

# Accessibility services and VPN apps get no pass: they are stopped like any other app.
special() {
    settings get secure enabled_accessibility_services | tr ':' '\n' | packages_in
    cmd package query-services --brief -a android.accessibilityservice.AccessibilityService | packages_in
    cmd package query-services --brief -a android.net.VpnService | packages_in
}

# Never touched: what the phone needs to ring, wake you and type.
exempt() {
    echo android
    echo io.spinup.launcher
    for p in com.android.settings com.android.systemui com.android.phone com.android.shell \
             com.google.android.gms com.google.android.gsf com.android.vending \
             com.android.deskclock com.google.android.deskclock; do echo $p; done
    for key in dialer_default_application sms_default_application; do
        settings get secure $key
    done
    ime list -s | packages_in
    cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | packages_in
    cmd package resolve-activity --brief -a android.intent.action.SET_ALARM | packages_in
}

# Guarded: installed apps, preinstalled apps with an icon, accessibility and VPN apps.
guarded() {
    exempt | sort -u > "$STATE/exempt"
    {
        pm list packages -3 | sed 's/^package://'
        special
        cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | packages_in
    } | sort -u | grep -vxF -f "$STATE/exempt"
}

on_screen() {
    dumpsys power | grep -q 'mWakefulness=Awake' || return 0
    dumpsys activity activities | grep -E 'ResumedActivity' |
        sed -n 's/.* u[0-9]* \([A-Za-z0-9_.]*\)\/.*/\1/p' | sort -u
}

restrict() {
    for p in $(guarded); do
        grep -q "^$p " "$STATE/restore" && continue
        mode=$(cmd appops get "$p" RUN_ANY_IN_BACKGROUND </dev/null | sed -n 's/^RUN_ANY_IN_BACKGROUND: \([a-z]*\).*/\1/p')
        bucket=$(am get-standby-bucket "$p" </dev/null)
        echo "$p ${mode:-default} $bucket" >> "$STATE/restore"
        cmd appops set "$p" RUN_ANY_IN_BACKGROUND ignore </dev/null
        am set-standby-bucket "$p" restricted </dev/null >/dev/null 2>&1 ||
            am set-standby-bucket "$p" rare </dev/null >/dev/null 2>&1
        log "restricted $p"
    done
}

sweep() {
    now=$(date +%s)
    shown=$(on_screen)
    for p in $shown; do echo "$now" > "$STATE/seen/$p"; done
    # screen on but nothing readable: do not guess
    if [ -z "$shown" ] && dumpsys power | grep -q 'mWakefulness=Awake'; then return; fi
    running=$(ps -A -o NAME | sed 's/:.*//' | sort -u)
    for p in $(guarded); do
        echo "$running" | grep -qxF "$p" || continue
        last=$(cat "$STATE/seen/$p" 2>/dev/null || echo 0)
        [ $((now - last)) -ge "$IDLE" ] || continue
        am force-stop "$p" </dev/null && log "stopped $p"
    done
}

alive() { [ -f "$STATE/pid" ] && grep -q guard "/proc/$(cat "$STATE/pid")/cmdline" 2>/dev/null; }

case "$1" in
preview)
    mkdir -p "$STATE"
    echo "Would be stopped when unused:"; guarded | sed 's/^/  /'
    echo "Left alone:"; sed 's/^/  /' "$STATE/exempt" | grep -v ' null$'
    ;;
start)
    mkdir -p "$STATE/seen"; touch "$STATE/restore"
    alive && { echo "already running"; exit 0; }
    [ -f "$STATE/datasaver" ] || cmd netpolicy get restrict-background > "$STATE/datasaver"
    cmd netpolicy set restrict-background true
    log "Data Saver on"
    restrict
    nohup setsid sh "$SELF" run >/dev/null 2>&1 &
    echo "started; log: $STATE/guard.log"
    ;;
run)
    echo $$ > "$STATE/pid"
    n=0
    while :; do
        sweep
        n=$((n + 1))
        [ $((n % 20)) -eq 0 ] && restrict   # picks up newly installed apps
        sleep "$TICK"
    done
    ;;
status)
    if alive; then echo "running"; else echo "NOT running"; fi
    tail -n 40 "$STATE/guard.log" 2>/dev/null
    ;;
stop)
    alive && kill "$(cat "$STATE/pid")"
    rm -f "$STATE/pid"
    [ -f "$STATE/restore" ] && while read -r p mode bucket; do
        cmd appops set "$p" RUN_ANY_IN_BACKGROUND "$mode" </dev/null
        am set-standby-bucket "$p" "$bucket" </dev/null >/dev/null 2>&1
    done < "$STATE/restore"
    grep -q enabled "$STATE/datasaver" 2>/dev/null || cmd netpolicy set restrict-background false
    rm -rf "$STATE/restore" "$STATE/datasaver" "$STATE/seen"
    log "stopped guard, settings restored"
    echo "stopped, settings restored"
    ;;
*)
    echo "usage: guard.sh preview|start|status|stop"; exit 2
    ;;
esac
