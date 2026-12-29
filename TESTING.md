# Testing

## What a case is

We test the diff with **cases**. A case asks one question: *if this one thing changes in an API, what
should the tool say?*

For example: a parameter becomes required.

| | |
|---|---|
| **Old document** | `limit` is an optional parameter of `GET /pets` |
| **New document** | the same, but `limit` is required |
| **Right answer** | `GET /pets` changed, and the change is incompatible |

A case is a folder with these three things, and its name says what changed: `parameter/required/set`.
It always states the right answer, even when the tool gets it wrong today.

To test new behaviour you add a case, not a JUnit class.

## Which cases must exist

The official JSON Schema of OpenAPI 3.1 decides that, and the build checks every step:

```
1. JSON Schema         objects, fields and their types
       ↓
2. checklist.yaml      must list every field with its standard cases
       ↓
3. folders             every listed case must exist
       ↓
4. running the cases   each one must pass, or be skipped with a reason
```

The same steps for one field, `required` of a Parameter:

1. the schema says it is a boolean;
2. a boolean can be set or unset, so `parameter/checklist.yaml` must list `set` and `unset`;
3. the folders `parameter/required/set` and `parameter/required/unset` must exist;
4. the tool compares the two documents in each, and must give the right answer.

If a step does not follow from the one before, the build fails. There are two exceptions, and both need
a written reason:

- **not applicable**: the case makes no sense for this field, so it has no folder;
- **skipped**: the tool gets the case wrong today. The case still runs, and when it starts to pass, the
  build fails until it is no longer listed as skipped.

Two things do not come from the schema. **Extra cases** are added by hand when someone thinks an edit
is worth testing. **Conversion cases** check that the same API written in two versions of OpenAPI is
reported as unchanged.

## Running

```bash
./mvnw -pl core -Dtest='Diff*' test                           # everything
./mvnw -pl core -Dtest=DiffTest -Ddiff=fields/schema/ test    # cases whose path contains this text
```

Each case prints `PASS`, `SKIP` or `FAIL`. A green build with many skipped tests is normal.

A full run also writes a report to `core/target/diff-report/`: `diff-results.json` with everything
about the suite, and `index.html`, a page that shows it. Open the page from a web server:

```bash
python3 -m http.server -d core/target/diff-report
```

The page for `master` is at https://openapitools.github.io/openapi-diff/test-cases/. Every push
to `master` updates it.

## Adding or changing a case

**You found a bug or want to test a behaviour.** Look in `fields/<object>/<field>/`. If there is no
case for it, add the folder and list it in the object's `checklist.yaml` with a description. Use
`other/` when the edit is not about one field.

**The tool gets a case wrong.** Check the case first. If it is right, add it to `skipped` with a label
that says what we plan to do, and the reason:

| Label | Meaning |
|---|---|
| `not covered yet` | the tool does not support this; we add it |
| `bug` | the tool supports this, but the answer is wrong; we fix it |
| `won't cover` | we decided not to support this, and the reason says why |

Never change `expected.yaml` to match the tool, not even for `won't cover`.

**You fixed the tool.** Cases that pass now show as `FAIL` with "passes now". Remove them from
`skipped`.

Add cases and fix the tool in separate changes: first the cases, skipped where the tool is wrong, then
the fix.

## Folders

```
core/src/test/resources/diff/
  fields/                 one edit to one field, in OpenAPI 3.1
    parameter/            the object, named as in the schema
      checklist.yaml
      required/           the field
        set/              the case: what changed
      other/              cases that are not about one field
  conversions/            the same API in two versions
    2.0-to-3.0/
      checklist.yaml
      body-parameter/     the case
    3.0-to-3.1/
```

- An object has one folder, wherever a document uses it. `components` is only about the Components
  Object itself: its entries added, removed or changed.
- `$ref` is the folder `ref`, allowed in every object. Fields without a fixed name are `path`,
  `status-code`, `expression` (callbacks), `scheme` (security requirement) and `extension` (`x-`).
- The code is in `core/src/test/java/org/openapitools/openapidiff/core/diff/`: `DiffMetaTest` checks
  steps 1 to 3, `DiffTest` runs the cases. The schema is in `core/src/test/resources/oas-schemas/`.

## Standard cases

| The field is | Standard cases |
|---|---|
| a boolean | `set` (absent to true), `unset` (true to absent) |
| a value | `added`, `removed`, `changed` |
| a limit (`maximum`, `minLength`, ...) | `added`, `removed`, `increased`, `decreased` |
| a list | `added`, `removed`, `item-added`, `item-removed` |
| a map of named entries | `added`, `removed`, `entry-added`, `entry-removed` |
| a nested object | `added`, `removed`; what is inside belongs to that object's own folder |
| a schema (`schema`, `items`, ...) | `added`, `removed`, `changed` (something inside it changes) |
| a list of schemas (`allOf`, ...) | those of a list, and `item-changed` |
| a map of schemas (`properties`, ...) | those of a map, and `entry-changed` |

What each schema change means is tested once, under `schema/`. Every other field that holds a schema
only needs a `changed` case, which shows that the tool looks inside it.

## `checklist.yaml`

It lists every case, and below that only the exceptions:

```yaml
title: Header Object                  # shown in the report
reference: OAS 3.1.0 section 4.8.21   # optional

cases:                                # everything we test, by field
  required:
    - set
    - unset
    - false-explicit: "required: false written explicitly, no change"
  style:
    - added
    - removed
    - changed
  other:
    - name-case-changed: header X-Rate respelled x-rate, no change

not-applicable:                       # standard cases that make no sense here, and why
  style:
    - changed: a header only allows style simple

skipped:                              # cases the tool gets wrong today: label and reason
  required:
    - false-explicit: "bug: an explicit default is treated as a difference"
```

A case with a description is an extra case; one without is a standard case. A conversion has no fields,
so its `cases` and `skipped` are plain lists. The usual reason for `not-applicable` is that the
field is REQUIRED, so a document without it is invalid.

## The files of a case

`old.yaml` and `new.yaml` are complete, valid documents.

- Start from the smallest document that contains the object.
- Make **one** edit, and change nothing else, not even formatting. The build cannot check this, so look
  at it in review.
- The edit must change the meaning. Writing a default explicitly does not; it can be an extra case that
  expects no change.
- Test something used in both requests and responses (a schema, for example) on both in one case:
  define it under `components`, and use it in the body of `POST /pets` and the `200` response of
  `GET /pets`.
- Use block-style YAML with two spaces, no anchors and no comments.

`expected.yaml` is the right answer. When nothing should be reported, it is just `changed: false`.

```yaml
changed: true
operations:                 # exactly the operations reported as changed
  GET /pets: incompatible
  POST /pets: compatible
added: []                   # exactly the new endpoints (may be left out)
removed: []                 # exactly the missing endpoints (may be left out)
result: incompatible        # the worst verdict of anything the change touches
note: optional free text
```

An edit to something operations inherit (global `security`, path-level `parameters`, `servers`) is
reported on every operation it takes effect on. Other edits outside operations, such as info or tags,
have `changed: true` and no operations. Renaming a component and all its references is not a change.

Quote operations with braces (`"GET /pets/{id}": compatible`) and texts that contain `: `.

### Which verdict is right

Write what is right for clients of the API, with the default configuration.

| Situation | Verdict |
|---|---|
| Request: the API accepts less than before, or demands something new | `incompatible` |
| Request: the API accepts more, or demands less | `compatible` |
| Response: a client may receive something new, or lose something it was guaranteed | `incompatible` |
| Response: the API returns less variety, or guarantees more | `compatible` |
| An endpoint, operation or server is removed or moved | `incompatible` |
| An endpoint, operation, optional input or server is added | `compatible` |
| A component that no operation uses is added, removed or changed | `compatible` |
| A webhook or callback is added, or a link is added, removed or changed | `compatible` |
| A webhook or callback is removed | `incompatible` |
| Only documentation changes: descriptions, examples, tags, info, `deprecated`, `x-` fields | `metadata` |
| The document cannot tell | `unknown` |

## Conversions

The plan for 3.x ([#942](https://github.com/OpenAPITools/openapi-diff/discussions/942)) is to convert
every document to 3.1 and then compare. So the field cases are only written in 3.1, and a conversion
case shows that an older spelling means the same: `nullable: true` in 3.0 is `type: [string, "null"]`
in 3.1. There is one case for everything that is written differently, and the answer is always
`changed: false`.

**The conversion to 3.1 does not exist yet.** Until then, the suite says nothing about how two 3.0
documents compare.

## What the build cannot check

- Whether a number is a limit: the schema does not say it, so a person decides.
- Whether an extra case or a conversion case is missing.
- Whether a reason or an `expected.yaml` is right. Some verdicts are still open, for example whether a
  changed `operationId` is breaking.

Not tested at all: several edits at once, and which configuration property changes a verdict.

## What stays in JUnit

- Very large and recursive schemas, and the reference cache: `LargeSchemaTest`, `RecursiveSchemaTest`,
  `ReferenceDiffCacheTest`.
- Invalid documents and references that cannot be resolved: `InvalidDocumentTest`,
  `OpenApiCompareTest`, `ExternalRefCheckTest`.
- Details a case cannot express: `PathDiffTest`, `OneOfDiscriminatorAliasTest`,
  `SecuritySchemeExtensionDiffTest` (an extension compared by a plugin).
- The renderers, and unit tests of single classes, the CLI and the Maven plugin.

## A new version of OpenAPI

1. Replace the files in `core/src/test/resources/oas-schemas/`, and adjust `OasSchema` if the schema is
   organised differently.
2. Move the field cases to the new version and change `DiffSuite.VERSION`. The build then lists every
   object and field without cases.
3. Add a `conversions/<old>-to-<new>/` folder with a case for everything that is written differently.
