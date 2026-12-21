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

**Who is affected:** anyone who fails a build on incompatible changes. A comparison that passed
with 2.x can fail with 3.0.

**What to do:** nothing, if you want these reported. To keep the 2.x behaviour, set
`incompatible.request.min.length.increased` or `incompatible.response.numeric.range.increased`
to `false` (`--config-prop` on the command line, `configProps` in the Maven plugin).
