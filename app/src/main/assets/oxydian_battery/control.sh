#!/system/bin/sh
# Comandi per l'app: control.sh set CHIAVE VALORE | apply | undo | logger-start | logger-stop | clear | report | status
MODDIR=${0%/*}
CONF=$MODDIR/battery.conf
PIDF=/data/local/tmp/oxydian_battery.pid
# numero del registro, solo se quel processo e' davvero il registro
logger_pid() { p=$(cat "$PIDF" 2>/dev/null); [ -n "$p" ] && grep -q oxydian_battery/logger.sh "/proc/$p/cmdline" 2>/dev/null && echo "$p"; }
case "$1" in
  set)
    k=$2; v=$3
    if grep -q "^$k=" "$CONF"; then sed -i "s/^$k=.*/$k=$v/" "$CONF"; else echo "$k=$v" >> "$CONF"; fi ;;
  apply) sh "$MODDIR/undo.sh"; sh "$MODDIR/apply.sh" ;;
  undo) sh "$MODDIR/undo.sh" ;;
  logger-start) nohup setsid sh "$MODDIR/logger.sh" >/dev/null 2>&1 & ;;
  logger-stop)
    p=$(logger_pid); [ -n "$p" ] && kill "$p" 2>/dev/null
    rm -f "$PIDF" ;;
  clear) rm -f /data/local/tmp/battery_log.csv /data/local/tmp/battery_log.csv.old /data/local/tmp/battery_top.log ;;
  report) sh "$MODDIR/report.sh" ;;
  status)
    if [ -n "$(logger_pid)" ]; then echo "logger=1"; else echo "logger=0"; fi
    grep -E '^(REPORT|LIMITS|SCANS_OFF)=' "$CONF"
    grep -v '^[[:space:]]*#' "$MODDIR/restrict.list" | sed 's/[^[:print:]]//g' | grep -v '^[[:space:]]*$' | sed 's/^/app=/' ;;
esac
