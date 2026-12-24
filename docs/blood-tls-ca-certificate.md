# `tls`: a server can't use a self-signed certificate made with `openssl req -x509`

A text for Blood's authors. It has not been sent.

## What happens

`openssl req -x509` marks the certificates it makes as an authority's (`basicConstraints` with `CA:TRUE`) unless told otherwise.
A server that is given such a certificate and its key can't be set up:

- `tls.ServerIdentity.from_pem` fails with `ServerConfigError.BadChain { fault: CaAsLeaf, depth: 0 }`.
- With a `tls.ServerIdentity` put together by hand from the certificate's DER and `tls.ServerKey.from_pem`, `tls.TlsServer.from_config`
  fails with the same error.

Seen with 0.0.19 and 0.0.21. Both functions check the chain with `cfg_chain_key` (`server_config.blood`), which asks `x509_leaf_policy`
(`x509/verify.blood`), the same rule by which a client judges a server's certificate.

## To see it

    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout key.pem -out cert.pem -days 30 -subj /CN=localhost

Then read both files and call:

    let id = tls.ServerIdentity.from_pem(cert, key, [])?

With `-addext basicConstraints=critical,CA:FALSE` added to the first command it works.

## Why it matters

People make certificates for tests, for one machine or for a small network with exactly this command, and give the client the
certificate itself to trust. Servers written in Java accept it, so a program that replaces one can't take over its keystore.

## What would help

Whether a certificate is good enough is for the client to judge. One of these would do:

- `from_pem` and `from_config` no longer look at `CA` for the server's own certificate. Clients (`verify_server_chain`) stay as strict as they are.
- A field in `ServerConfig`, for example `allow_ca_leaf: bool = false`, and the same choice for `from_pem`.
