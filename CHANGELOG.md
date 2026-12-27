# Changelog

## 0.1.0 (2026-12-27)

- First version: `stringify`, `parse`, `serialize` and `deserialize` for the
  superjson 2 format, byte for byte the same as superjson 2.2.7.
- `Serializer` with dedupe, `registerClass`, `registerSymbol`,
  `registerCustom` and `allowErrorProps`; `SuperJson` with a shared default.
- `JsMap`, `JsSet`, `JsRegExp`, `JsUrl`, `JsError`, `TypedArray`,
  `JsSymbol` and `Js.UNDEFINED`; `BigInteger` and `Instant` for bigints and
  dates.
