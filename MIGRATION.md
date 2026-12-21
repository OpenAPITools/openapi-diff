# Migration guide

What you have to do when you upgrade to a new major version. Only changes that need action are
listed here; the full list of changes is in the
[release notes](https://github.com/OpenAPITools/openapi-diff/releases).

## From 2.x to 3.0

3.0 is in development on `master`. Entries are added as changes are merged.

| Area | Change | Action |
|---|---|---|
| Comparison results | [Raised request `minLength` and widened response range are incompatible by default](#raised-request-minlength-and-widened-response-range-are-incompatible-by-default) | none, or switch two properties off |
| Comparison results | [Numeric bounds are compared by value](#numeric-bounds-are-compared-by-value) | none |

### Comparison results

Changes to what is reported for the same two documents.

#### Raised request `minLength` and widened response range are incompatible by default

**What changed**

| Change in the API | 2.x | 3.0 |
|---|---|---|
| Request: `minLength` raised or added | compatible | incompatible |
| Response: `maximum` raised or removed, `minimum` lowered or removed | compatible | incompatible |
| Response: `exclusiveMaximum` or `exclusiveMinimum` changed from `true` to `false`, or removed | compatible | incompatible |

**Who is affected**

Anyone who fails a build on incompatible changes. A comparison that passed with 2.x can fail
with 3.0.

**What to do**

Nothing, if you want these reported. To keep the 2.x behaviour, set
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

#### Numeric bounds are compared by value

**What changed**

`minimum` and `maximum` are compared as numbers. In 2.x they were compared by their digits, so
`10` against `10.0` was reported as a raised bound, and `1.5` against `2` as a lowered one.

**Who is affected**

Anyone whose documents write bounds with different numbers of decimal places. Some comparisons
that were reported as incompatible are now compatible or unchanged, and some the other way round.

**What to do**

Nothing. The 3.0 result is the correct one; there is no property to restore the old comparison.
