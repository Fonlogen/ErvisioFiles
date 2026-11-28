#!/usr/bin/env bash
# Starts a throw-away Samba server used by SmbFileProviderTest.
# Share "test" at /srv/smbtest, user "ervisio" / "ervisio-pass".
set -euo pipefail
SUDO=""
if [ "$(id -u)" != "0" ]; then SUDO="sudo"; fi
if ! command -v smbd >/dev/null; then
  $SUDO apt-get update -q
  $SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y -q samba
fi
$SUDO mkdir -p /srv/smbtest
$SUDO useradd -M -s /usr/sbin/nologin ervisio 2>/dev/null || true
$SUDO chown ervisio /srv/smbtest
$SUDO tee /etc/samba/smb.conf >/dev/null <<'CONF'
[global]
   workgroup = WORKGROUP
   server role = standalone server
   server min protocol = SMB2
   map to guest = never
   log level = 1
   smb ports = 445
[test]
   path = /srv/smbtest
   read only = no
   valid users = ervisio
   force user = ervisio
CONF
printf 'ervisio-pass\nervisio-pass\n' | $SUDO smbpasswd -a -s ervisio
$SUDO pkill smbd 2>/dev/null || true
$SUDO smbd -D
sleep 2
echo "Samba ready"
