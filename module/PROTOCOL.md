# Spinup protocol v1

Implemented in `src/auth.rs` and `app/src/main/java/io/spinup/Protocol.java`, tested against a shared vector.

## Encoding

A message is a sequence of fields. Each field is a 4-byte big-endian length followed by that many bytes (at most 65536). Integers are fixed-width big-endian inside their field. Text is UTF-8. Decoders reject truncation, wrong widths, unknown versions and trailing bytes.

| Message | Fields, in order |
|---|---|
| Request | `spinup/request/v1`, version u32 = 1, run_id (16), nonce (32), issued_at u64, expires_at u64, workload_id, command, argument count u32 (≤ 256), one field per argument |
| Result | `spinup/result/v1`, run_id (16), SHA-256 of the request, exit_code u32, output |
| Run key statement | `spinup/runkey/v1`, run_id (16), run public key |

Signatures are ECDSA P-256 with SHA-256, DER-encoded, over the whole message. Public keys are 65-byte uncompressed points.

## Challenge and replay

- The module creates a random run_id and nonce for every run. One challenge authorizes one command.
- A request is accepted only if `expires_at - issued_at` is 1 to 300 seconds, `issued_at` is at most 30 seconds in the future, and it has not expired.
- The challenge is consumed by the first request that passes every check, before execution.
- Replay state and run keys are not persisted. After a restart or interruption the run no longer exists, so its old requests are rejected.

## Results

The device key (trusted by the verifier) signs the run key; the run key signs exactly one result and is then discarded. The verifier checks that chain, the run_id and the request hash before showing anything.

## Errors

Any failure rejects the request. Nothing runs, nothing is retried with weaker checks, and no profile is substituted. A rejected request does not consume the challenge.

## Open before hardware

- How the module gets trustworthy time.
- How the verifier learns and pins the device key.
- How large outputs are chunked (v1 limits a field to 65536 bytes).
