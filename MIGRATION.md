# Migration guide

What you have to do when you upgrade to a new major version. Only changes that need action are
listed here; the full list of changes is in the
[release notes](https://github.com/OpenAPITools/openapi-diff/releases).

Each entry says what changed, who is affected and what to do.

## From 2.x to 3.0

3.0 is in development on `master`. Entries are added as changes are merged.

### Two more changes are reported as incompatible by default

| Change | 2.x | 3.0 |
|---|---|---|
| Request: `minLength` raised or added | compatible | incompatible |
| Response: `maximum` raised or removed, `minimum` lowered or removed | compatible | incompatible |
| Response: `exclusiveMaximum` or `exclusiveMinimum` changed from `true` to `false`, or removed | compatible | incompatible |

**Who is affected:** anyone who fails a build on incompatible changes. A comparison that passed
with 2.x can fail with 3.0.

**What to do:** nothing, if you want these reported. To keep the 2.x behaviour, set
`incompatible.request.min.length.increased` or `incompatible.response.numeric.range.increased`
to `false`:

```bash
openapi-diff old.yaml new.yaml --config-prop incompatible.request.min.length.increased:false
```

```xml
<configProps>
  <incompatible.response.numeric.range.increased>false</incompatible.response.numeric.range.increased>
</configProps>
```

Bounds are now also compared as numbers: `10` and `10.0` are the same bound, and `1.5` is lower
than `2`. In 2.x they were compared by their digits, which reported some unchanged or lowered
bounds as raised and the other way round.
