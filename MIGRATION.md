# Migration guide

What can change for you when you upgrade to a new major version: every change that can give you
a different result, a failing build or a compile error, and what to do about it. The full list
of changes is in the [release notes](https://github.com/OpenAPITools/openapi-diff/releases).

## From 2.x to 3.0

3.0 is in development on `master`. Entries are added as changes are merged.

### Comparison results

The same two documents can get a different result than with 2.x.

| Change in the API | 2.x | 3.0 | To get the 2.x result |
|---|---|---|---|
| Request: `minLength` raised or added | compatible | incompatible | set `incompatible.request.min.length.increased` to `false` |
| Response: `maximum` raised or removed, `minimum` lowered or removed, an exclusive bound made inclusive | compatible | incompatible | set `incompatible.response.numeric.range.increased` to `false` |
| Security: a requirement added to an operation that had none | compatible | incompatible | set `incompatible.security.requirements.decreased` to `false` |
| Security: requirements removed, so that no authentication is needed | incompatible | compatible | not possible; the 3.0 result is the correct one |
| `minimum` or `maximum` written with different decimal places (`10` and `10.0`, `1.5` and `2`) | compared by their digits, so sometimes wrong | compared as numbers | not possible; the 3.0 result is the correct one |

Setting a property:

```bash
openapi-diff old.yaml new.yaml --config-prop incompatible.request.min.length.increased:false
```

```xml
<configProps>
  <incompatible.request.min.length.increased>false</incompatible.request.min.length.increased>
</configProps>
```
