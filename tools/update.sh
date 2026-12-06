#!/system/bin/sh

cd "$(dirname "$0")"
echo "[$(date '+%Y-%m-%d %H:%M:%S')] update started in $(pwd)"

log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"
}

log "remounting /system rw"
mount -o remount,rw /system || { log "ERROR: remount rw failed"; exit 1; }

for f in system/app/org.y1helm.launcher.apk system/app/rockbox.apk system/app/com.innioasis.y1.apk \
         system/etc/install-recovery.sh system/etc/init.d/99Y1ButtonScript \
         system/usr/keylayout/Stock.kl system/usr/keylayout/Generic.kl system/media/bootanimation.zip; do
    log "copying $f -> /$f"
    cp -f "$f" "/$f" || log "ERROR: failed to copy $f"
done
for so in system/lib/*.so; do
    log "copying $so -> /system/lib/$(basename "$so")"
    cp -f "$so" "/system/lib/$(basename "$so")" || log "ERROR: failed to copy $so"
done
chmod 755 /system/etc/install-recovery.sh /system/etc/init.d/99Y1ButtonScript

log "remounting /system ro"
mount -o remount,ro /system

for f in data/LeanKeyKeyboardPro_v5.2.15_r.apk data/gocurl data/cacert.pem; do
    log "copying $f -> /$f"
    cp -f "$f" "/$f" || log "ERROR: failed to copy $f"
done
chmod 755 /data/gocurl

log "reinstalling keyboard"
pm install -r /data/LeanKeyKeyboardPro_v5.2.15_r.apk || log "ERROR: keyboard install failed"

sync
log "update done"
log "rebooting"
reboot
