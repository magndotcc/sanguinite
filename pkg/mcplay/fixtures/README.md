# mcplay fixture generator

`Fixtures.java` generates every hex fixture used by `pkg/mcplay/*_tests.blood` by
encoding real vanilla 26.4.1 packet objects through their `STREAM_CODEC`s. It uses
the vanilla codec oracle setup already present on this machine
(`/tmp/mc-oracle/classpath.txt`, `/tmp/mc-ref-26/generated/reports/packets.json`).

Run:

```sh
CP=$(cat /tmp/mc-oracle/classpath.txt)
javac -cp "$CP" Fixtures.java
java -cp "$CP:." Fixtures /tmp/mcplay-fixtures
```

Output:

- `fixtures3.txt`: one `packet_name=hex` line for each of the 145 clientbound play
  packets, matching the `packet <name>` tests in `packets_1_tests.blood` ..
  `packets_5_tests.blood`.
- `variants.txt`: one `case_name=hex` line for every multi-variant packet case,
  metadata serializer, particle option, debug value and typed-builder case in
  `variants_1_tests.blood` .. `variants_4_tests.blood`.
- `variant_hints.txt`: raw encoded sub-values (for example the recipe display entry,
  slot display or inline dialog NBT) that the corresponding Blood test passes into a
  builder. Keep this file alongside `variants.txt` when regenerating tests.
- `fails3.txt` and `variant_fails.txt`: should be empty.

The `waypoint_empty` test reuses the base `waypoint` fixture line from
`fixtures3.txt`.
