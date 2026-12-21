# Migration guide

What can change for you when you upgrade to a new major version: every change that can give you
a different result, a failing build or a compile error. Each entry says what to do about it,
even when the answer is "nothing". The full list of changes is in the
[release notes](https://github.com/OpenAPITools/openapi-diff/releases).

## From 2.x to 3.0

3.0 is in development on `master`. Entries are added as changes are merged.

| Area | Change | Action |
|---|---|---|
| Comparison results | [A raised request `minLength` is incompatible by default](#a-raised-request-minlength-is-incompatible-by-default) | none, or switch a property off |
| Comparison results | [A widened response range is incompatible by default](#a-widened-response-range-is-incompatible-by-default) | none, or switch a property off |
| Comparison results | [Numeric bounds are compared by value](#numeric-bounds-are-compared-by-value) | review results that changed |

### Comparison results

Changes to what is reported for the same two documents.

#### A raised request `minLength` is incompatible by default

**What changed**

| Change in the API | 2.x | 3.0 |
|---|---|---|
| Request: `minLength` raised or added | compatible | incompatible |

**Who is affected**

Anyone who fails a build on incompatible changes. A comparison that passed with 2.x can fail
with 3.0.

**What to do**

Nothing, if you want this reported. To keep the 2.x behaviour, set
`incompatible.request.min.length.increased` to `false`:

```bash
openapi-diff old.yaml new.yaml --config-prop incompatible.request.min.length.increased:false
```

```xml
<configProps>
  <incompatible.request.min.length.increased>false</incompatible.request.min.length.increased>
</configProps>
```

#### A widened response range is incompatible by default

**What changed**

| Change in the API | 2.x | 3.0 |
|---|---|---|
| Response: `maximum` raised or removed, `minimum` lowered or removed | compatible | incompatible |
| Response: `exclusiveMaximum` or `exclusiveMinimum` changed from `true` to `false`, or removed | compatible | incompatible |

**Who is affected**

Anyone who fails a build on incompatible changes. A comparison that passed with 2.x can fail
with 3.0.

**What to do**

Nothing, if you want this reported. To keep the 2.x behaviour, set
`incompatible.response.numeric.range.increased` to `false`:

```bash
openapi-diff old.yaml new.yaml --config-prop incompatible.response.numeric.range.increased:false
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

If a comparison that passed with 2.x now fails on a `minimum` or `maximum`, the change it reports
is real: 2.x missed it. Treat it like any other incompatible change in your API. There is no
property that restores the old comparison. To accept the change without failing the build,
switch off the check that reports it: `incompatible.request.numeric.range.decreased` for
requests, `incompatible.response.numeric.range.increased` for responses.
