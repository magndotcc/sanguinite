#!/bin/bash
# keys.sh OUTDIR: makes the keystores the tests read, with Java 25's keytool and OpenSSL 3, and records what Java's own
# reader finds in each (cases.tsv). Keys are new on every run and good for nothing else.
set -eu
here=$(cd "$(dirname "$0")" && pwd); mkdir -p "$1"; out=$(cd "$1" && pwd); cd "$out"; rm -f ./*.p12 ./*.pem list.txt
w=$(mktemp -d -p "$HOME/.cache/bmc-ws"); trap 'rm -rf "$w"' EXIT
add() { printf '%s\t%s\n' "$1" "$2" >> list.txt; }
kt=$(ls /usr/lib/jvm/java-25*/bin/keytool | head -1)
java() { local n=$1; shift; "$kt" -J-Xmx128m -genkeypair -alias server -validity 9000 -dname "CN=localhost" -ext san=dns:localhost,ip:127.0.0.1 -storetype PKCS12 -keystore "$n.p12" -storepass secret1 "$@" 2>/dev/null; add "$n" secret1; }
java java-rsa -keyalg RSA -keysize 2048 & java java-ec -keyalg EC -groupname secp256r1 & wait
java java-p384 -keyalg EC -groupname secp384r1 & java java-ed -keyalg Ed25519 & wait
# A kind of key Java can use and this server not.
java java-p521 -keyalg EC -groupname secp521r1
# A second key in the same file.
cp java-ec.p12 java-two.p12
"$kt" -J-Xmx128m -genkeypair -alias other -validity 9000 -dname "CN=other" -storetype PKCS12 -keystore java-two.p12 -storepass secret1 -keyalg EC -groupname secp256r1 2>/dev/null; add java-two secret1
# An authority, one below it, and a server's certificate signed by that one.
o() { openssl "$@" 2>/dev/null; }
o req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout $w/root.key -out root.pem -days 9000 -subj "/CN=Test root" -addext "keyUsage=critical,keyCertSign,cRLSign"
o req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout $w/mid.key -out $w/mid.csr -subj "/CN=Test middle"
o x509 -req -in $w/mid.csr -CA root.pem -CAkey $w/root.key -CAcreateserial -days 9000 -out $w/mid.pem -extfile <(printf 'basicConstraints=critical,CA:TRUE\nkeyUsage=critical,keyCertSign\n')
o genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out $w/leaf.key
o req -new -key $w/leaf.key -out $w/leaf.csr -subj "/CN=localhost"
o x509 -req -in $w/leaf.csr -CA $w/mid.pem -CAkey $w/mid.key -CAcreateserial -days 9000 -out $w/leaf.pem -extfile <(printf 'subjectAltName=DNS:localhost,IP:127.0.0.1\nkeyUsage=critical,digitalSignature\n')
cat root.pem $w/mid.pem > $w/chain.pem   # the wrong way round on purpose: order comes from the names
p() { local n=$1 pass=$2; shift 2; o pkcs12 -export -inkey $w/leaf.key -in $w/leaf.pem -certfile $w/chain.pem -name server -out "$n.p12" -passout "pass:$pass" "$@"; add "$n" "$pass"; }
p ssl secret1
p ssl-128 secret1 -keypbe AES-128-CBC -certpbe AES-128-CBC -macalg sha1
p ssl-192 secret1 -keypbe AES-192-CBC -certpbe AES-192-CBC -macalg sha384
p ssl-512 secret1 -macalg sha512 -iter 5000
p ssl-3des secret1 -keypbe PBE-SHA1-3DES -certpbe PBE-SHA1-3DES -macalg sha1
p ssl-3des-two secret1 -keypbe PBE-SHA1-2DES -certpbe PBE-SHA1-2DES -macalg sha1
p ssl-open-certs secret1 -certpbe NONE
p ssl-open-key secret1 -keypbe NONE
p ssl-long "$(printf 'a long password, %.0s' $(seq 8))"
p ssl-umlaut "Schlüssel"
p ssl-rc2 secret1 -legacy
# Signed by itself: by OpenSSL's defaults it says it is an authority, and told not to.
self() { o req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout $w/$1.key -out $w/$1.pem -days 9000 -subj "/CN=localhost" "${@:2}"; o pkcs12 -export -inkey $w/$1.key -in $w/$1.pem -name server -out "$1.p12" -passout pass:secret1; add "$1" secret1; }
self ssl-self
self ssl-own -addext basicConstraints=critical,CA:FALSE
p ssl-nomac secret1 -nomac
o pkcs12 -export -nokeys -in $w/leaf.pem -out only-certs.p12 -passout pass:secret1; add only-certs secret1
# The wrong password, and none.
for n in java-rsa ssl ssl-3des; do cp $n.p12 $n-wrong.p12; add $n-wrong secret2; cp $n.p12 $n-none.p12; add $n-none ""; done
cp $w/leaf.pem leaf.pem
"$here/../../../tools/java" -Xmx256m "$here/Keys.java" "$out"
wc -l cases.tsv
# The first bytes of an OpenSSL client that speaks TLS 1.2 at most, and of one that offers both.
hello() { local port=$((20000 + RANDOM % 20000)); timeout 3 nc -l -p $port > "$1" < /dev/null & sleep 0.3; timeout 2 openssl s_client -connect 127.0.0.1:$port $2 < /dev/null > /dev/null 2>&1 || true; wait $! 2>/dev/null || true; [ -s "$1" ]; }
hello hello-12.bin -tls1_2
hello hello-both.bin ""
