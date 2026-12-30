#!/usr/bin/env bash
# Tries 2pct-vpn on a pretend home network: internet - router - Pi and another computer, and two guests elsewhere.
# For a throwaway Linux machine only, as root: it installs into /etc. Needs wireguard-tools, wireguard-go, qrencode, netcat-openbsd.
set -uo pipefail
[ ! -e /etc/2pct-vpn ] || { echo "2pct-vpn is installed on this machine. Not touching it."; exit 1; }
cd "$(dirname "$0")" || exit 1
T=$(mktemp -d); bad=0
export WG_QUICK_USERSPACE_IMPLEMENTATION=wireguard-go
in_() { local ns=$1; shift; ip netns exec "$ns" "$@"; }
ok() { local what=$1; shift; if "$@" >/dev/null 2>&1; then echo "ok    $what"; else echo "FAIL  $what"; bad=1; fi; }
no() { local what=$1; shift; if "$@" >/dev/null 2>&1; then echo "FAIL  $what"; bad=1; else echo "ok    $what"; fi; }
stop() { for ns in net router pi pc g1 g2; do ip netns pids $ns 2>/dev/null | xargs -r kill 2>/dev/null; ip netns del $ns 2>/dev/null; done; }
trap stop EXIT
stop
for ns in net router pi pc g1 g2; do ip netns add $ns; in_ $ns ip link set lo up; done
wire() { ip link add "$2" netns "$1" type veth peer name "$5" netns "$4"; in_ "$1" ip addr add "$3" dev "$2"; [ -z "$6" ] || in_ "$4" ip addr add "$6" dev "$5"; in_ "$1" ip link set "$2" up; in_ "$4" ip link set "$5" up; }
wire router wan 203.0.113.2/24 net w0 203.0.113.1/24
wire g1 e0 198.51.100.2/24 net w1 198.51.100.1/24
wire g2 e0 198.51.101.2/24 net w2 198.51.101.1/24
wire pi eth0 192.168.1.10/24 router l1 ''
wire pc eth0 192.168.1.20/24 router l2 ''
in_ router ip link add br0 type bridge; in_ router ip addr add 192.168.1.1/24 dev br0; in_ router ip link set br0 up
in_ router ip link set l1 master br0; in_ router ip link set l2 master br0
in_ router ip route add default via 203.0.113.1; in_ pi ip route add default via 192.168.1.1; in_ pc ip route add default via 192.168.1.1
in_ g1 ip route add default via 198.51.100.1; in_ g2 ip route add default via 198.51.101.1
for ns in router net; do in_ $ns sysctl -qw net.ipv4.ip_forward=1; done
in_ net ip addr add 9.9.9.9/32 dev lo
in_ router iptables -t nat -A POSTROUTING -o wan -j MASQUERADE
in_ router iptables -t nat -A PREROUTING -i wan -p udp --dport 51820 -j DNAT --to 192.168.1.10
in_ pi iptables -P FORWARD DROP # As Docker leaves it.
listen() { in_ "$1" python3 -c 'import http.server,sys
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s): s.send_response(200); s.end_headers(); s.wfile.write(s.client_address[0].encode())
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(("0.0.0.0",int(sys.argv[1])),H).serve_forever()' "$2" & }
for p in 80 8080 6881 25; do listen net $p; done; listen pc 80; listen pi 8082; listen pi 22; listen g1 80; sleep 1

mkdir "$T/bin"
printf '#!/bin/sh\nexit 0\n' > "$T/bin/apt-get"
printf '#!/bin/sh\nexit 1\n' > "$T/bin/upnpc"
printf '#!/bin/sh\necho 203.0.113.2\n' > "$T/bin/curl"
printf '#!/bin/sh\ncase "$1" in restart) wg-quick down tvvpn; exec wg-quick up tvvpn;; disable) exec wg-quick down tvvpn;; esac\n' > "$T/bin/systemctl"
chmod +x "$T"/bin/*; mkdir -p /etc/systemd/system
vpn() { in_ pi env PATH="$T/bin:$PATH" SUDO_USER= HOME="$T" "$@"; }
get() { in_ "$1" curl -s --max-time 4 "$2"; }
join() { sed '/^DNS/d' "/etc/2pct-vpn/people/$2.conf" > "$T/$1.conf"; in_ $1 wg-quick down "$T/$1.conf" 2>/dev/null; in_ $1 wg-quick up "$T/$1.conf" >"$T/$1.log" 2>&1; }

vpn ./2pct-vpn setup >"$T/setup" 2>&1; echo "setup exit $?"; grep -v '^\[#\]' "$T/setup"
for who in mom-tv dad-phone; do vpn 2pct-vpn add $who >"$T/$who" 2>&1 || { echo "FAIL add $who"; bad=1; }; done
no "a bad name is refused" vpn 2pct-vpn add ../../etc/x
no "the same name twice is refused" vpn 2pct-vpn add mom-tv
ok "only root can read invites" test "$(stat -c %a /etc/2pct-vpn/people /etc/2pct-vpn/people/mom-tv.conf /etc/wireguard/tvvpn.conf | tr '\n' ' ')" = "700 600 600 "
join g1 mom-tv; join g2 dad-phone
ok "a guest leaves through this home" test "$(get g1 http://9.9.9.9/)" = 203.0.113.2
ok "a second guest does too" test "$(get g2 http://9.9.9.9/)" = 203.0.113.2
ok "a streaming port works" get g1 http://9.9.9.9:8080/
no "torrent-like ports are refused" get g1 http://9.9.9.9:6881/
no "the mail port is refused" get g1 http://9.9.9.9:25/
no "a guest cannot open a computer at home" get g1 http://192.168.1.20/
no "a guest cannot open the router" in_ g1 ping -c1 -W2 192.168.1.1
no "a guest cannot open the Pi at home" get g1 http://192.168.1.10:8082/
no "a guest cannot open the Pi in the tunnel" get g1 http://10.66.77.1:22/
no "guests cannot reach each other" get g2 http://10.66.77.2/
ok "the home itself still works" test "$(get pc http://9.9.9.9/)" = 203.0.113.2
ok "list shows who is connected" bash -c "[ \$(ip netns exec pi 2pct-vpn list | tee /dev/stderr | grep -c 'connected now') = 2 ]"
vpn 2pct-vpn ports all >/dev/null; ok "everything works after 'ports all'" get g1 http://9.9.9.9:6881/
no "home stays closed after 'ports all'" get g1 http://192.168.1.20/
vpn 2pct-vpn ports web >/dev/null
vpn 2pct-vpn remove mom-tv >/dev/null
no "a removed guest is cut off" get g1 http://9.9.9.9/
ok "the other guest is not" get g2 http://9.9.9.9/
key=$(cat /etc/2pct-vpn/server.key); vpn ./2pct-vpn setup >/dev/null 2>&1
ok "running setup again keeps the invites" test "$key" = "$(cat /etc/2pct-vpn/server.key)"
sleep 1; join g2 dad-phone; ok "and they still connect" get g2 http://9.9.9.9/
vpn 2pct-vpn uninstall
no "uninstall leaves no files" ls /etc/2pct-vpn /etc/wireguard/tvvpn.conf /usr/local/sbin/2pct-vpn
no "uninstall leaves no firewall rules" bash -c "ip netns exec pi iptables-save | grep -i -e tvvpn -e 2pct"
[ $bad = 0 ] && echo "All good." || echo "Something failed."
exit $bad
