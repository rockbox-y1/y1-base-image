#!/system/bin/sh

cd "$(dirname "$0")"
echo "[$(date '+%Y-%m-%d %H:%M:%S')] update started in $(pwd)"

log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"
}

log "remounting /system rw"
mount -o remount,rw /system || { log "ERROR: remount rw failed"; exit 1; }

log "copying $f -> /$f"
cp -f "system/app/rockbox.apk" "/system/app/rockbox.apk" || log "ERROR: failed to copy $f"

for so in system/lib/*.so; do
    log "copying $so -> /system/lib/$(basename "$so")"
    cp -f "$so" "/system/lib/$(basename "$so")" || log "ERROR: failed to copy $so"
done

log "remounting /system ro"
mount -o remount,ro /system

sync
log "update done"
log "rebooting"
reboot
