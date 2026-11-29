# Grep Tool Reference

## Metadata
- **Executable**: `grep`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `20a35a4c18f2fe9e6305c1cbf866b9c0fcc3f957132ae66028c99ec353bb0a80`

## Commands
### `execute`
Print lines that match patterns

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-b` | `byteOffset` | `BOOLEAN` | Print 0-based byte offset with each line |
| `-Eiq` | `extendedIgnoreCaseQuiet` | `BOOLEAN` | Extended regex, case-insensitive, suppress output |
| `-Eq` | `extendedQuiet` | `BOOLEAN` | Extended regex and suppress output |
| `-o` | `onlyMatching` | `BOOLEAN` | Print only the matched parts of a matching line |
| `-qE` | `quietExtended` | `BOOLEAN` | Suppress output and use extended regex |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `pattern` | `STRING` | `true` | Search pattern |
| `files` | `STRING` | `false` | Input file paths |
