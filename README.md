# superjson for Java

Read and write [superjson](https://github.com/flightcontrol-hq/superjson)
payloads on the JVM.

superjson is the JavaScript library that tRPC, Next.js and Blitz apps use to
send what plain JSON loses: dates, `Map`, `Set`, `bigint`, `undefined`,
`NaN`, regular expressions, errors and shared or circular references. When a
Java service has to talk to one of those apps, the payloads look like this:

```json
{"json":{"at":"2026-12-20T06:30:15.123Z","ids":["1","2"]},
 "meta":{"values":{"at":["Date"],"ids":["set",{"0":["bigint"],"1":["bigint"]}]},"v":1}}
```

This library turns that into Java values and back, and writes **the same
bytes superjson writes**, so both sides can read each other's output.

- superjson 2 format: `stringify`, `parse`, `serialize`, `deserialize`
- Registered classes, symbols and custom types, error properties and dedupe,
  as in superjson
- Shared and circular values stay one Java object, both ways
- No dependencies, Java 11 or newer

## Install

From [JitPack](https://jitpack.io/#Abdulmoueed6Alvi/superjson-java) (no account needed). Maven:

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.Abdulmoueed6Alvi</groupId>
  <artifactId>superjson-java</artifactId>
  <version>v0.1.0</version>
</dependency>
```

Gradle: add `maven { url = uri("https://jitpack.io") }` to `repositories`, then
`implementation("com.github.Abdulmoueed6Alvi:superjson-java:v0.1.0")`.

Maven Central (`io.github.abdulmoueed6alvi:superjson`) is planned.

## Use

```java
Map<String, Object> value = new LinkedHashMap<>();
value.put("at", Instant.parse("2026-12-20T06:30:00Z"));
value.put("tags", JsSet.of("java", "trpc"));
value.put("big", new BigInteger("1180591620717411303424"));

String text = SuperJson.stringify(value);
// {"json":{"at":"2026-12-20T06:30:00.000Z","tags":["java","trpc"],"big":"1180591620717411303424"},
//  "meta":{"values":{"at":["Date"],"tags":["set"],"big":["bigint"]},"v":1}}

Map<?, ?> back = (Map<?, ?>) SuperJson.parse(text);
Instant at = (Instant) back.get("at");
```

`serialize` and `deserialize` work with the `{"json": ..., "meta": ...}` map
instead of a string, which is what you need when the payload sits inside a
bigger JSON body, such as a tRPC response's `result.data`. They take and give
plain maps and lists, so they fit Jackson or Gson; `SuperJson.parseJson`
reads plain JSON if you have no JSON library. `examples/TrpcClient.java`
sends an input and reads a saved response.

## Types

| JavaScript               | Java, writing                                         | Java, reading                     |
|--------------------------|-------------------------------------------------------|-----------------------------------|
| plain object             | `Map` with string keys, a record                      | `LinkedHashMap<String, Object>`   |
| array                    | `List`, other non-set `Collection`, Java arrays       | `ArrayList<Object>`               |
| number                   | any `Number`                                          | `Integer`, `Long` or `Double`     |
| `undefined`              | `Js.UNDEFINED`                                        | `Js.UNDEFINED`                    |
| `NaN`, `±Infinity`, `-0` | `Double`                                              | `Double`                          |
| `bigint`                 | `BigInteger`, a `Long` beyond ±(2⁵³−1)                | `BigInteger`                      |
| `Date`                   | `Instant`, `Date`, `OffsetDateTime`, `ZonedDateTime`  | `Instant`                         |
| `Map`                    | `JsMap`, a `Map` with other keys                      | `JsMap`                           |
| `Set`                    | `JsSet`, any `java.util.Set`                          | `JsSet`                           |
| `RegExp`                 | `JsRegExp`, `java.util.regex.Pattern`                 | `JsRegExp`                        |
| `URL`                    | `JsUrl`, `URI`, `URL`                                 | `JsUrl`                           |
| `Error`                  | any `Throwable` (its cause too)                       | `JsError`                         |
| typed arrays             | `TypedArray`                                          | `TypedArray`                      |

All classes are in `io.github.abdulmoueed6alvi.superjson`. An enum is written
as its name and a `Character` as a string. A `Float` is written as its
shortest decimal (`0.1f` becomes `0.1`). Any other object needs
`registerClass` or `registerCustom`, or `stringify` throws a
`SuperJsonException`.

- `JsMap` and `JsSet` keep insertion order and match keys as JavaScript does:
  strings, numbers (`1` matches `1.0`), booleans, `null`, `Js.UNDEFINED` and
  bigints by value (`NaN` matches `NaN`, `-0` matches `0`), everything else,
  lists and maps included, by identity.
- `JsError` carries the error's `name()`, message, `jsCause()` (any value, when
  `hasCause()`), `stack()` and the properties allowed with `allowErrorProps`.
  A Java exception is sent with its simple class name as the name.
- `TypedArray` holds its values the way the typed array would: integers wrap
  or clamp to the kind's range, `Float32Array` values are rounded to float
  precision, the 64-bit kinds hold `BigInteger`s.

## Shared and circular values

```java
Map<String, Object> shared = new LinkedHashMap<>(Map.of("id", 1));
Map<String, Object> node = new LinkedHashMap<>();
node.put("a", shared);
node.put("b", shared);
node.put("self", node);

Map<?, ?> back = (Map<?, ?>) SuperJson.parse(SuperJson.stringify(node));
back.get("a") == back.get("b");   // true
back.get("self") == back;         // true
```

`new Serializer(true)` writes a repeated value once, with `null` in its other
places, as superjson's `dedupe` option does.

## Classes, symbols and custom types

```java
Serializer sj = new Serializer()
    .registerClass(Point.class)                         // sent as ["class", "Point"]
    .registerClass(Secret.class, "Secret", List.of("label"))   // only these properties
    .registerSymbol(MARKER, "marker")                   // matched by identity
    .registerCustom("decimal",
        v -> v instanceof BigDecimal, v -> v.toString(), v -> new BigDecimal((String) v));
sj.allowErrorProps("code");                             // also send error.code
```

A registered class needs a no-argument constructor (its fields are set by
reflection) or must be a record. `SuperJson`'s static methods use a shared
default `Serializer`; `SuperJson.registerClass` and the others register there.

## Compatibility

- Format: superjson 2 (`v: 1` paths, and the older paths of payloads without
  `v`).
- Tested against superjson 2.2.7 on Node 22: 40,000 random values written by
  JavaScript (with and without dedupe; dates, bigints, Maps and Sets with
  object keys, typed arrays, errors with causes, odd keys with dots and
  backslashes, lone surrogates, shared and circular references) are read and
  rewritten by Java byte for byte, and 40,000 random values written by Java
  are read and rewritten by JavaScript the same way.
- An invalid date is written as `null`, as `JSON.stringify` does; superjson
  itself throws on one.

## Development

```sh
cd src/test/js && npm ci && cd ../../..   # superjson 2.2.7, for the comparison tests
mvn test
```

The comparison tests are skipped when Node.js or superjson are missing;
`SUPERJSON_REQUIRE_JS=1` makes that an error, `SUPERJSON_RANDOM_CASES=4000`
runs more random values and `SUPERJSON_RANDOM_START` picks the first one.

## License

MIT. This is a port of superjson, also MIT licensed; see `LICENSE`.
