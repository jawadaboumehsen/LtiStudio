# Head Tool Reference

## Metadata
- **Executable**: `head`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2f990e7472d0c4dc6826c4afd827c61288d8a7f5e12debe8b116a99eeab7b83e`

## Commands
### `execute`
Output the first part of files

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-c` | `bytes` | `STRING` | Print the first NUM bytes |
| `-n` | `lines` | `STRING` | Print the first NUM lines |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --bytes
- --lines
- --quiet
- --verbose
- --zero-terminated
- -c
- -n
- -q
- -v
- -z
