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
4. running the cases   each one must pass, or be a known failure
```

The same steps for one field, `required` of a Parameter:

1. the schema says it is a boolean;
2. a boolean can be set or unset, so `parameter/checklist.yaml` must list `set` and `unset`;
3. the folders `parameter/required/set` and `parameter/required/unset` must exist;
4. the tool compares the two documents in each, and must give the right answer.

The build fails when any step does not follow from the one before, so a forgotten object, field or
case cannot go unnoticed. There are two exceptions, and both need a written reason:

- **not applicable**: the case makes no sense for this field, so it has no folder;
- **known failure**: the tool gets the case wrong today. The list of known failures is the list of
  gaps in the tool.

Two things do not come from the schema. **Extra cases** are added by hand when someone thinks an edit
is worth testing. **Conversion cases** check that the same API written in two versions of OpenAPI is
reported as unchanged.

The rest of this file has the details.

## Running

```bash
./mvnw -pl core -Dtest='Diff*' test                                # everything, writes the report
./mvnw -pl core -Dtest=DiffTest -Ddiff=fields/schema/ test         # only cases whose path contains this text
```

Each case prints one line while it runs:

| Line | Meaning | Counted by Maven as |
|---|---|---|
| `PASS` | the tool reports what the case expects | passed |
| `KNOWN` | the tool disagrees, and the case is listed as a known failure | skipped |
| `FAIL` | the tool disagrees and the case is not listed, or it is listed but passes now | failed |

So a green build with many skipped tests is normal. It means there is no *new* disagreement.

A full run writes `core/target/diff-report.md`: one row per object with the number of cases,
passes and known failures, followed by every known failure with its note. Known failures are
split into "not detected" (the change is not seen, is seen in the wrong place, or the tool
crashes) and "wrong verdict" (seen in the right place, classified differently).

## Where things are

| What | Where |
|---|---|
| The cases | `core/src/test/resources/diff/` |
| The runner (`DiffTest`) and the consistency checks (`DiffMetaTest`) | `core/src/test/java/org/openapitools/openapidiff/core/diff/` |
| The official OpenAPI schema used for the completeness check | `core/src/test/resources/oas-schemas/` |

```
core/src/test/resources/diff/
  fields/                       What does an edit to this field of this object mean?
    parameter/                  the object, named as in the official schema
      checklist.yaml
      required/                 the field
        set/                    the case: what changed
        unset/
        false-explicit/
      other/                    cases that are not about one field
  conversions/                  Is this the same API, written in two versions?
    2.0-to-3.0/                 Swagger 2.0 against OpenAPI 3.0.3
      checklist.yaml
      body-parameter/           the case
    3.0-to-3.1/                 OpenAPI 3.0.3 against OpenAPI 3.1.0
```

Under `fields/` every level has one meaning, **object / field / case**. So
`parameter/required/set` reads as "parameter: `required` was set".

- **An object has one folder, wherever a document uses it.** `parameter` has the cases for a
  parameter written in an operation, on a path, or under `components`. The folder `components` is
  only about the Components Object itself: its entries added, removed or changed.
- **A field folder is the field name** without `$`: `$ref` is `ref`. Fields without a fixed name have
  the folders `path`, `status-code`, `expression` (callbacks), `scheme` (security requirement) and
  `extension` (`x-` fields).
- `ref` is allowed in every object, for cases about a `$ref` used in its place.
- Field cases are written in OpenAPI 3.1; the name of a conversion folder says which two versions
  it compares. The build checks the first line of every `old.yaml` and `new.yaml`.
- Nothing else may be in these folders.

## The files of a case

A case is a folder with exactly three files.

```
fields/request-body/required/set/
  old.yaml         a complete, valid document
  new.yaml         the same document with exactly one edit
  expected.yaml    what a correct tool reports
```

### `expected.yaml`

```yaml
changed: true                        # must the tool report any difference at all?
operations:                          # exactly the operations reported as changed, each with its verdict
  GET /pets: incompatible
  POST /pets: compatible
added: []                            # exactly the endpoints reported as new (may be left out)
removed: []                          # exactly the endpoints reported as missing (may be left out)
result: incompatible                 # the verdict for the whole document
note: optional free text
```

- The lists are compared exactly, so a change reported on the wrong operation fails the case.
- Verdicts are `metadata`, `compatible`, `incompatible` or `unknown`.
- `result` is the worst verdict of anything the change touches. It is required when `changed` is
  `true` (the build allows leaving it out only while no case of the same object states one).
- Verdicts are checked with the default configuration only. Which configuration property
  controls a verdict is not tested.
- A case that expects no change is just `changed: false`.
- Quote operations that contain braces (`"GET /pets/{id}": compatible`) and notes that contain
  `: `.

The runner also checks, for every case, that both documents are valid for the parser, that they
are not identical, and that each one compared with itself reports no difference.

### Which verdict is right

Write what is right for clients of the API, not what the tool says today.

| Situation | Verdict |
|---|---|
| Request side (parameters, request bodies, their schemas, security): the API accepts less than before, or demands something new | `incompatible` |
| Request side: the API accepts more, or demands less | `compatible` |
| Response side (responses, headers, their schemas): a client may receive something it could not before, or lose something it was guaranteed | `incompatible` |
| Response side: the API returns less variety, or guarantees more | `compatible` |
| An endpoint, operation or server is removed or moved | `incompatible` |
| An endpoint, operation, optional input or server is added | `compatible` |
| A component that no operation uses is added, removed or changed | `compatible` |
| Documentation only: descriptions, summaries, titles, examples, external docs, tags, info, contact, license, `deprecated`, extensions | `metadata` |
| The document cannot tell | `unknown` |

A change that is harmless on one side and breaking on the other gets a different verdict on each
operation, and `incompatible` overall.

### Where a change is reported

- An edit inside an operation is reported on that operation.
- An edit to something operations inherit is reported on every operation it takes effect on.
  That applies to global `security`, path-level `parameters`, and `servers` at any level. An
  operation that overrides the inherited value is not affected.
- Anything else outside operations expects `changed: true` and no operations: info, tags,
  path-item summary and description, extensions on the root or a path item, components nothing
  uses.
- A component renamed with every reference updated is not a change.

### Rules for the two documents

1. Start from the smallest document that contains the object:

   ```yaml
   openapi: 3.1.0
   info:
     title: pets
     version: "1"
   paths:
     /pets:
       get:
         operationId: listPets
         responses:
           "200":
             description: OK
   ```

2. `new.yaml` is `old.yaml` with **one** edit. Nothing else may differ, not even formatting. The
   build cannot check this, so look at it in review.
3. The edit must change the meaning of the document. Writing a default value explicitly is not
   an edit; it can be an extra case that expects no change.
4. Something used on both the request and the response side (a schema, for example) is tested on
   both in one case. Define it once under `components`, reference it from the request body of
   `POST /pets` and from the `200` response of `GET /pets`, and expect both operations.
5. Block-style YAML, two-space indent, no anchors, no comments. Flow style only for empty values
   (`{}`, `[]`).

## The two kinds of case

**Field cases** (`fields/`) are the bulk. Both documents are OpenAPI 3.1 and differ by
one edit to one field. Everything above describes them.

A schema can appear in many places: in a body, a parameter, a header, the `items` of an array. Two
kinds of field case cover this together:

- the cases under `schema/` test what each change means, mostly in a body:
  `schema/maxLength/decreased`, `schema/enum/item-removed`;
- every field that holds a schema has a `changed` case, which shows that the tool looks inside
  that field: `parameter/schema/changed`, `schema/items/changed`. One simple edit is
  enough, usually another `type`.

Not every change is repeated in every place.

**Conversion cases** (`conversions/`) are different: `old.yaml` and `new.yaml` are the *same API*
in two versions of the specification, and `expected.yaml` is always `changed: false`. There is
one case per thing that is spelled or structured differently between the two versions. If a
version cannot express something, there is no case for it.

### Why there are no field cases for 2.0 and 3.0

The plan for 3.x ([#942](https://github.com/OpenAPITools/openapi-diff/discussions/942)) is to
convert every document to 3.1 and then compare. Older versions are then covered in two steps:

1. a conversion case shows that `nullable: true` in 3.0 means `type: [string, "null"]` in 3.1;
2. a field case shows that adding `"null"` to `type` in 3.1 is seen, with the right verdict.

Together they show that a `nullable` change between two 3.0 documents is seen. For this to hold,
everything an older version writes differently needs a conversion case.

**The conversion to 3.1 does not exist yet.** Until it does, the tool compares 3.0 documents
directly, and some 3.0 changes are seen that the same change in 3.1 is not (a changed `type`, for
example). The suite says nothing about how two 3.0 documents compare today.

## Standard and extra cases

The official schema says what kind of value a field holds, and that decides which cases must exist.
These are its **standard cases**:

| The field is | Standard cases | Meaning |
|---|---|---|
| a boolean | `set`, `unset` | absent to true; true to absent |
| a value | `added`, `removed`, `changed` | applies to documentation and `x-` fields too |
| a limit (`maximum`, `minLength`, ...) | `added`, `removed`, `increased`, `decreased` | |
| a list | `added`, `removed`, `item-added`, `item-removed` | the whole list appears or disappears; one item more or fewer |
| a map of named entries | `added`, `removed`, `entry-added`, `entry-removed` | the same for a map |
| a nested object | `added`, `removed` | what is inside it belongs to that object's own folder |
| a schema (`schema`, `items`, `not`, ...) | `added`, `removed`, `changed` | `changed`: something inside the schema changes |
| a list of schemas (`allOf`, ...) | those of a list and `item-changed` | something inside one schema of the list changes |
| a map of schemas (`properties`, ...) | those of a map and `entry-changed` | something inside one schema of the map changes |

Everything else is an **extra case**: someone thought it is worth testing.

## The checklist

Every object has one `checklist.yaml`. It lists every case, and below that only the exceptions.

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

known-failures:                       # cases the tool gets wrong today, and how
  required:
    - false-explicit: "reported as changed: an explicit default is treated as a difference"
```

- Every section is written the same way: the field, then its cases, as the folders are.
- **A case with a description is an extra case; one without is a standard case.** The build checks
  this against the schema.
- A case that is not under `not-applicable` or `known-failures` passes.
- The usual reason for `not-applicable` is that the field is REQUIRED, so a document without it is
  invalid.
- A conversion has no fields, so its `cases` and `known-failures` are plain lists.

## What the build checks

`DiffMetaTest` checks steps 1 to 3 of [the picture above](#which-cases-must-exist), and `DiffTest` does
step 4. Both run on every build.

| Level | The build fails when |
|---|---|
| object | the schema has an object without a folder, or a folder is not an object of the schema |
| field | a folder is not a field of that object |
| case | the checklist does not list the standard cases of the field, or a listed case has neither a folder nor a reason under `not-applicable` |

A few more checks keep the files in step:

- every case folder is listed, and every case that is not standard has a description;
- `not-applicable` only names standard cases, `known-failures` only names existing cases, and both
  give a reason;
- a case that is not a known failure passes, and a known failure fails.

### What this does not guarantee

- **A person decides whether a number is a limit.** The schema cannot tell that `maximum` needs
  `increased` and `decreased` where `multipleOf` needs `changed`.
- **Extra cases exist only if someone thought of them.** That includes the places an object can be
  in: a server, for example, can be on the root, a path or an operation.
- **Conversion checklists are plain lists.** Nothing proves that every spelling is in them.
- **A case can be wrong.** The build proves that a case exists, not that its documents or its
  expectation are right.

## What is not a case

A few JUnit tests remain for things a case cannot express:

- `LargeSchemaTest`, `RecursiveSchemaTest`, `ReferenceDiffCacheTest`: very large and recursive
  schemas, and the reference cache;
- `PathDiffTest`: which path is matched when several have the same shape, and the error when
  two cannot be told apart;
- `InvalidDocumentTest`: documents that are not valid, which a case cannot be;
- `OneOfDiscriminatorAliasTest`: several discriminator values that point at the same schema,
  including recursive ones, with assertions on which mapping entries are reported;
- `SecuritySchemeExtensionDiffTest`: an extension compared by a plugin;
- `OpenApiCompareTest`, `ExternalRefCheckTest`: reading documents and failing early on references
  that cannot be resolved;
- `ChangedNumericRangeTest` and other unit tests of single classes;
- the renderer tests under `output/`, which only check that some output is produced;
- unit tests of utilities and of the CLI and Maven plugin.

Nothing in the build stops someone adding a JUnit test for diff behaviour; that it should be a
case is a convention.

## Maintaining the suite

### You fixed something in the tool

Run the suite. Every known failure that now passes shows as `FAIL` with the message "passes now".
Remove those lines from `known-failures` in the object's checklist. Never leave them: a stale entry
fails the build on purpose, so the list stays true.

### The tool gets a case wrong

First re-check the case: are both documents valid, is there exactly one edit, is the expectation
really what a correct tool should say? If yes, add the case under `known-failures` with a note
that says what the tool does:

```yaml
known-failures:
  pattern:
    - changed: "not detected: pattern is not compared"
  description:
    - changed: reported on POST only; the response side is not seen
  example:
    - added: crashes with ClassCastException in SchemaDiff
  required:
    - unset: reported incompatible; making a request body optional is compatible
```

The report works out on its own whether the change is missed or only gets the wrong verdict. Never
change `expected.yaml` to match the tool.

### You found a bug or want to pin down a behaviour

1. Find the folder of the object and the field: `fields/<object>/<field>/`. Use `other/` when the
   edit is not about one field.
2. If it is a standard case of the field, it already exists; look at it.
3. Otherwise create the case folder with the three files, and list it with a description under `cases`
   in the object's checklist.
4. Run it. If the tool is wrong, list the case as a known failure and fix the tool in a separate
   change.

### A standard case makes no sense for a field

Keep it under `cases`, and add it to `not-applicable` with the reason.

### A new version of the specification

1. Replace the files in `core/src/test/resources/oas-schemas/` with the schema of the new version
   and adjust `OasSchema` if the schema is organised differently.
2. Rewrite the field cases to the new version, and change `DiffSuite.VERSION`. The
   build then lists every new object and field that has no case.
3. Add a `conversions/<old>-to-<new>/` folder with a case for everything that is spelled
   differently.

### Keep changes separate

Do not fix the tool in the same change that adds cases. Add the cases first, with their known
failures; then fix the tool and remove the known failures.
