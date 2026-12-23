# mcproto vanilla fixtures

`Fixtures.java` decodes every `inputs.tsv` packet body with vanilla 26.4.1's own
`STREAM_CODEC`, requires it to consume the whole body, and re-encodes it with the
same codec. The resulting hex in `/tmp/mcproto-fixtures-output.tsv` is what
`fixtures_tests.blood` embeds; all 119 packet bodies were generated this way and
verified against vanilla's codecs.

Run from the repository root (the oracle classpath is in `/tmp/mc-oracle/classpath.txt`):

```sh
RAI=$(cat /tmp/mc-oracle/classpath.txt)
/usr/lib/jvm/java-25-openjdk-amd64/bin/java -cp "$RAI" \
  pkg/mcproto/fixtures/Fixtures.java \
  pkg/mcproto/fixtures/inputs.tsv /tmp/mcproto-fixtures-output.tsv
```

If the oracle classpath is absent, extract the inner jar and libraries from
`/tmp/mc-ref-26/server.jar` (`META-INF/versions/26.4.1/server-26.4.1.jar` and
`META-INF/libraries/...`) and put them on the classpath instead.
