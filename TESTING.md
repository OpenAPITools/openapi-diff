# Testing

This file explains how the behaviour of the diff is tested, how the pieces fit together, and what
to do when you add or change something. A short summary is in the Testing section of `README.md`.

## The idea in five sentences

1. Behaviour is tested with **cases**: an old document, a new document that differs by one edit,
   and the result a correct tool must report.
2. The cases follow the OpenAPI specification, not the code: every object, every field of it, and
   every standard kind of edit to that field has a case.
3. Each group of cases has a **checklist** that names them all, and the build compares the
   checklists with the official OpenAPI 3.1 schema, so a forgotten object, field or check fails the
   build.
4. A case says what is **right**. When the tool disagrees, the case is listed as a **known
   failure**; the list of known failures is the list of gaps in the tool.
5. To test new behaviour you add a case, not a JUnit class. The JUnit tests that asserted on diff
   results have been removed.

## Running

```bash
./mvnw -pl core -Dtest='Diff*' test                                # everything, writes the report
./mvnw -pl core -Dtest=DiffTest -Ddiff=/content/schema/ test     # only cases whose path contains this text
```

Each case prints one line while it runs:

| Line | Meaning | Counted by Maven as |
|---|---|---|
| `PASS` | the tool reports what the case expects | passed |
| `KNOWN` | the tool disagrees, and the case is listed as a known failure | skipped |
| `FAIL` | the tool disagrees and the case is not listed, or it is listed but passes now | failed |

So a green build with many skipped tests is normal. It means there is no *new* disagreement.

A full run writes `core/target/diff-report.md`: one row per area with the number of cases,
passes and known failures, followed by every known failure with its note. Known failures are
split into "not detected" (the change is not seen, is seen in the wrong place, or the tool
crashes) and "wrong verdict" (seen in the right place, classified differently).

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

## Where things are

| What | Where |
|---|---|
| The cases | `core/src/test/resources/diff/` |
| The runner (`DiffTest`) and the consistency checks (`DiffMetaTest`) | `core/src/test/java/org/openapitools/openapidiff/core/diff/` |
| The official OpenAPI schema used for the completeness check | `core/src/test/resources/oas-schemas/` |

```
core/src/test/resources/diff/
  fields/                       What does an edit to this field of this object mean?
    ...                         both documents are OpenAPI 3.1; the folders are listed below
  conversions/                  Is this the same API, written in two versions?
    2.0-to-3.0/                 Swagger 2.0 against OpenAPI 3.0.3
    3.0-to-3.1/                 OpenAPI 3.0.3 against OpenAPI 3.1.0
```

An **area** is a folder with one `checklist.yaml` and one sub-folder per case. Under `fields/`
an area is one object of the specification, and the areas are nested like an OpenAPI document:

```
fields/
  openapi/                      the fields of the document root
  info/
    contact/
    license/
  servers/
    variables/
  paths/
    path-item/                  /pets
      operation/                get, post, ...
        parameters/
        requestBody/
          content/              the Media Type Object
            schema/             split by kind of keyword:
                                types, numbers, strings, arrays, objects, composition,
                                conditional, references, discriminator, xml
            examples/
            encoding/
        responses/
          response/             200, 404, default, ...
            headers/
            links/
        callbacks/
  webhooks/
  components/                   entries added, removed, unused, or changed behind a $ref
    securitySchemes/            can only be defined here
      flows/
        flow/                   implicit, password, ...
  security/
  tags/
  externalDocs/
  reference/                    $ref, which can be in many places
```

Things to know about this layout:

- A folder is named after the field that holds the object. Where the document has a free name or
  several names, the folder is named after the object: `path-item`, `operation`, `response`, `flow`.
- **Objects are where an operation uses them, not under `components`.** `components` and `$ref` are
  only a way to write a document: the tool compares what the operation ends up with. A case may
  still use `$ref`, for example to change one schema in a request and a response at once.
- **An object that can be in many places has one folder.** `schema` and `content` are under
  `requestBody`, but their cases cover responses too, and `parameters` covers path-level ones.
- An area folder can hold cases and other areas side by side: `info/` has the case `title-changed/`
  and the area `contact/`. The folder with a `checklist.yaml` is the area.
- The build checks that every folder is named after a field of the object above it.
- Field cases are written in OpenAPI 3.1; the name of a conversion folder says which
  two versions it compares. The build checks the first line of every
  `old.yaml` and `new.yaml` against the folder it is in.
- Nothing else may be in these folders.

## A case

A case is a folder with exactly three files.

```
fields/paths/path-item/operation/requestBody/required-set/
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
  `true` (the build allows leaving it out only while no case of the area states one).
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
   an edit; it can be an extra check that expects no change.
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

- the cases under `content/schema/` test what each change means, mostly in a body:
  `max-length-decreased`, `enum-item-removed`;
- every field that holds a schema has a `changed` case, which shows that the tool looks inside
  that field: `schema-changed` of a parameter, `items-changed` of an array. One simple edit is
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

## The checklist

Every area has one `checklist.yaml`. It names every case of the area, so one file tells you what
is tested, what was deliberately left out, and what the tool gets wrong today.

```yaml
covers: [header]                      # the objects this area covers, as the schema names them
title: Header Object                  # shown in the report
reference: OAS 3.1.0 section 4.8.21   # optional

fields:                               # every field of the object, named as in the specification
  required:
    standard-checks: [set, unset]     # the standard list for this kind of field (table below)
    extra-checks:                     # anything else worth testing about this field
      false-explicit: "required: false written explicitly, no change"
  style:
    standard-checks: [added, removed, changed]
  schema:
    standard-checks: [added, removed, changed]
  "^x-":                              # a patterned field, written as the schema writes it
    case-prefix: extension            # the cases are extension-added, extension-removed, ...
    standard-checks: [added, removed, changed]

checks:                               # cases that are not about one field
  name-case-changed: header X-Rate respelled x-rate, no change

not-applicable:                       # a standard check that makes no sense here, and why
  style-changed: a header only allows style simple

known-failures:                       # cases the tool gets wrong today, and what it does
  required-false-explicit: "reported as changed: an explicit default is treated as a difference"
```

**Case folder names** are the field in kebab-case, a dash, and the check: `required` + `set` is
`required-set`, `maxLength` + `decreased` is `max-length-decreased`, `$ref` + `inlined` is
`ref-inlined`. A patterned field cannot start a folder name, so it adds a `case-prefix`.
`not-applicable` and `known-failures` use these full folder names.

A field that is tested in another area has only `covered-by: fields/...` (the path of that area) and no checks.

Conversion areas have no fields. Their checklist is only `title`, `checks` and `known-failures`.

### Standard checks

Every field gets the list that fits what it is. Copy the list as it stands; the build rejects any
other.

| The field is | `standard-checks` | Meaning |
|---|---|---|
| a boolean | `[set, unset]` | absent to true; true to absent |
| a value | `[added, removed, changed]` | applies to documentation too |
| a limit (`maximum`, `minLength`, ...) | `[added, removed, increased, decreased]` | |
| a list | `[added, removed, item-added, item-removed]` | the whole list appears or disappears; one item more or fewer |
| a map of named entries | `[added, removed, entry-added, entry-removed]` | the whole map appears or disappears; one entry more or fewer |
| a nested object | `[added, removed]` | what is inside it belongs to that object's own area |
| a schema (`schema`, `items`, `not`, ...) | `[added, removed, changed]` | `changed`: something inside the schema changes |
| a list of schemas (`allOf`, ...) | the list checks and `item-changed` | something inside one schema of the list changes |
| a map of schemas (`properties`, ...) | the map checks and `entry-changed` | something inside one schema of the map changes |
| an `x-` field | `[added, removed, changed]` | |

When a standard check cannot be done, list it under `not-applicable` with the reason. The usual
reason is that the field is REQUIRED, so a document without it is invalid.

## How completeness is checked

`DiffMetaTest` runs on every build and compares the checklists with the official OpenAPI schema.
It answers three questions.

**1. Is every object of the specification covered?**
The schema lists every object. Each checklist names the objects it covers under `covers`. The
build fails when an object has no checklist.

**2. Is every field of the object in the checklist?**
The schema lists the fields of each object, including patterned ones such as `^x-`. The build
fails when a field is missing from `fields`, and when `fields` names something the specification
does not have (`$ref` is always allowed). An object split over several areas, like the Schema
Object, is checked across all of them.

**3. Does every field have all its standard checks?**
The schema says what each field is: a boolean, a list, a map, a schema, a nested object or a plain
value.
The build fails when a field uses a list that does not fit, and when a check from the list has
neither a case folder nor a reason under `not-applicable`.

A few more checks keep the files in step:

- every case folder is named in a checklist, and every name in a checklist has a case folder;
- `not-applicable` only names standard checks, and `known-failures` only names existing cases;
- a known failure that starts with `verdict:` really is only a wrong verdict, and any other one is
  not.

### What this does not guarantee

- **`covered-by` is only checked for an area that exists.** Nothing proves that the area really
  tests the field.
- **Objects other than schemas have no `changed` check.** A server, for example, can be on the
  root, a path or an operation; cases for each place are extra checks.
- **A person decides whether a number is a limit.** The schema cannot tell that `maximum` needs
  `increased` and `decreased` where `multipleOf` needs `changed`.
- **Extra checks exist only if someone thought of them.**
- **Conversion checklists are plain lists.** Nothing proves that every spelling is in them.
- **A case can be wrong.** The build proves that a case exists, not that its documents or its
  expectation are right.

## Maintaining the suite

### You fixed something in the tool

Run the suite. Every known failure that now passes shows as `FAIL` with the message "passes now".
Remove those lines from `known-failures` in the area's checklist. Never leave them: a stale entry
fails the build on purpose, so the list stays true.

### The tool gets a case wrong

First re-check the case: are both documents valid, is there exactly one edit, is the expectation
really what a correct tool should say? If yes, add the case under `known-failures` with a note
that says what the tool does:

```yaml
known-failures:
  pattern-changed: "not detected: pattern is not compared"
  description-changed: "reported on POST only; the response side is not seen"
  example-added: "crashes with ClassCastException in SchemaDiff"
  required-unset: "verdict: reported incompatible; making a request body optional is compatible"
```

Start the note with `verdict:` when the change is seen in the right place and only the
classification differs. Never change `expected.yaml` to match the tool.

### You found a bug or want to pin down a behaviour

1. Find the area of the object the edit is about.
2. If it is a standard check of a field, the case already exists; look at it.
3. Otherwise add an entry under that field's `extra-checks` (or under `checks` if it is not about
   one field), and create the case folder with the three files.
4. Run the area. If the tool is wrong, list the case as a known failure and fix the tool in a
   separate change.

### A field is missing, or the specification gained one

Add the field under `fields` with the standard list for its kind, and write a case for each
check. The build tells you which case folders are missing.

### A check makes no sense for a field

List it under `not-applicable` with the reason. Do not shorten the standard list.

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
