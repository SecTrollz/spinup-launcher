#!/bin/sh
# WireGuard server for Spinup Launcher (Ubuntu/Debian). Run as root on the server:
#   sh wireguard-setup.sh PHONE_PUBLIC_KEY
# Also allow inbound UDP 51820 in the server's firewall (on AWS, its security group).
set -eu
PHONE=${1:-}
DIR=${WG_DIR:-/etc/wireguard}
SYSCTL=${SYSCTL_FILE:-/etc/sysctl.d/99-spinup.conf}
echo "$PHONE" | grep -Eqx '[A-Za-z0-9+/]{43}=' || { echo "usage: $0 PHONE_PUBLIC_KEY" >&2; exit 1; }
if [ -e "$DIR/wg0.conf" ] && ! grep -q '^# spinup' "$DIR/wg0.conf"; then
    echo "$DIR/wg0.conf exists and was not written by this script; not touching it" >&2
    exit 1
fi
apt-get update -qq
apt-get install -y -qq wireguard-tools iptables iproute2
OUT=$(ip -4 route show default | awk '{print $5; exit}')
[ -n "$OUT" ] || { echo "no default network interface" >&2; exit 1; }
umask 077
mkdir -p "$DIR"
[ -s "$DIR/server.key" ] || wg genkey > "$DIR/server.key"
cat > "$DIR/wg0.conf" <<CONF
# spinup
[Interface]
Address = 10.66.0.1/24
ListenPort = 51820
PrivateKey = $(cat "$DIR/server.key")
PostUp = iptables -t nat -A POSTROUTING -s 10.66.0.0/24 -o $OUT -j MASQUERADE; iptables -A FORWARD -i %i -j ACCEPT; iptables -A FORWARD -o %i -m state --state RELATED,ESTABLISHED -j ACCEPT
PostDown = iptables -t nat -D POSTROUTING -s 10.66.0.0/24 -o $OUT -j MASQUERADE; iptables -D FORWARD -i %i -j ACCEPT; iptables -D FORWARD -o %i -m state --state RELATED,ESTABLISHED -j ACCEPT

[Peer]
PublicKey = $PHONE
AllowedIPs = 10.66.0.2/32
CONF
echo 'net.ipv4.ip_forward=1' > "$SYSCTL"
sysctl -q -p "$SYSCTL"
systemctl enable wg-quick@wg0
systemctl restart wg-quick@wg0
echo "Server public key: $(wg pubkey < "$DIR/server.key")"
echo "Server address:    <this server's public IP>:51820"
