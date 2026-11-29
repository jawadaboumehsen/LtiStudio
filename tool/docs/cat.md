# Cat Tool Reference

## Metadata
- **Executable**: `cat`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `0d5c6788b9e87eb2f6672ae7dd1fb1fc9e4d13b930d988f28e4c040ff5b79c19`

## Commands
### `execute`
Read and output file contents

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --number
- --number-nonblank
- --show-all
- --show-ends
- --show-nonprinting
- --show-tabs
- --squeeze-blank
- -A
- -E
- -T
- -b
- -n
- -s
- -v
