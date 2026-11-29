# Base64 Tool Reference

## Metadata
- **Executable**: `base64`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `6ea972c8cb3fe829c13a030c2b4f4a5194f792d7305b19005197d085aad5001f`

## Commands
### `execute`
Base64 encode or decode data

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `decode` | `BOOLEAN` | Decode data |
| `-w` | `wrap` | `STRING` | Wrap encoded lines after COLS character |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `file` | `STRING` | `false` | Input file path |

## Compatibility and Quirks
### Explicit Exclusions
- --decode
- --ignore-garbage
- --wrap
- -d
- -i
- -w
