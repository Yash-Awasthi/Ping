# Roll call export

Two files come out of one session: a CSV for spreadsheets and a printable PDF sheet. Neither
depends on a contact file (`.vcf`); both are built from the session's roster and the marks taken in
it, and neither changes the database schema.

## One session per file

An export always covers exactly one roll-call session. The file is named after the class label with
everything except letters, digits and `-` removed, then the extension:

- `attendance-Physics.csv`
- `attendance-Physics.pdf`

An empty or fully stripped label falls back to `class`. The class label is free text, so two
sessions of the same class produce the same file name; the file picker lets the user rename a
second one.

## CSV columns

The first line is always the header, in this exact order:

```text
roll,name,status,time,note
```

| Column | Type | Values |
| --- | --- | --- |
| `roll` | text | The student's roll number as stored: letters, digits and `-`, upper-cased, at most 16 characters. Primary key of the row within the export. |
| `name` | text | The student's name, at most 24 characters. For an unlisted check-in (a roll that is not on the class list) this repeats the roll. |
| `status` | enum | Exactly one of `absent`, `present`, `late`. |
| `time` | timestamp or empty | When the mark was first seen, in the phone's local time zone, as `yyyy-MM-dd HH:mm:ss`. Empty when `status` is `absent`. |
| `note` | text or empty | The stored flag, untranslated: empty, `manual`, `late`, `other phone`, or `new roll`. Empty when `status` is `absent`. |

`status` is derived, never stored:

- `absent`: no attendance row for the roll in this session.
- `late`: the row's flag is `late`.
- `present`: any other row, including `manual`, `other phone` and `new roll` flags.

`note` keeps the raw flag so a reader can tell a manual mark from a phone check-in. A `new roll`
note means the student answered but is not on the imported class list; they are still exported,
after the listed students, sorted by roll.

Rows follow the roster order the screen shows, which is the order the class list was imported
plus anyone added later; unlisted check-ins come last, sorted by roll.

## Encoding and quoting

- The file is UTF-8 with no byte-order mark.
- One record per line, terminated by a single LF (`0x0A`). The last record also ends with LF.
- Quoting follows RFC 4180: a field containing a comma, a double quote, a carriage return or a line
  feed is written inside double quotes, and every double quote inside it is doubled.
- A newline inside a quoted field is part of that field, not the start of a new record.
- Fields that need no quoting are written as-is, so the file stays readable in a plain editor.

The LF terminator is the one deliberate difference from RFC 4180, which asks for CRLF; readers that
accept either are fine, and Android text tools read LF without conversion.

Examples:

| Stored value | Written field |
| --- | --- |
| `Doe, Jane` | `"Doe, Jane"` |
| `Jo "JJ" Doe` | `"Jo ""JJ"" Doe"` |
| two lines, `Doe` then `Jane` | `"Doe` + LF + `Jane"` |
| `back\slash` | `back\slash` (no quoting needed) |
| `=cmd` | `'=cmd` |

The apostrophe on `=cmd` is a guard: a field starting with `=`, `+`, `-`, `@`, a tab or a carriage
return is prefixed with `'` so a spreadsheet does not treat it as a formula. That changes the
written value, so a reader importing the file back must strip one leading `'` from such a field.
Roll numbers that start with `-` are affected too.

## PDF sheet

The PDF is a printable A4 sheet for one session, written as PDF 1.4 with an uncompressed content
stream and a real cross-reference table. No font is embedded: the text uses the base-14 Helvetica
and Helvetica-Bold fonts.

- Title line: `<class label> - yyyy-MM-dd HH:mm`, dated in the phone's local time zone.
- Header row: `Roll`, `Name`, `Status`.
- One row per student in CSV order, with the same `absent` / `present` / `late` values.
- Footer: `Page n of m`.
- Up to 36 rows per page; a longer roster continues on the next page. An empty roster still
  produces one valid page with a `No students in this session.` line.
- Roll and name are capped at 16 and 48 characters, so a crafted value cannot run across a column.

The sheet is ASCII only. Accented Latin letters are folded to their base letter (`e` with an acute
accent becomes `e`); letters that do not decompose are mapped explicitly (`ss`, `ae`, `oe`, `o`,
`l`, `d`, `th`); any other character, including scripts outside Latin, becomes `?`. The choice
avoids embedding a font while keeping the file renderable by every PDF viewer.
