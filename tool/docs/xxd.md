# Xxd Tool Reference

## Metadata
- **Executable**: `xxd`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `b18a89abfa47b36fc3f3516e6672cbf2c8e10c7b19c9787a96b9254c6f76a457`

## Commands
### `execute`
Make a hexdump or do the reverse

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-l` | `length` | `STRING` | Stop after <len> octets |
| `-p` | `plain` | `BOOLEAN` | Output in postscript continuous plain hexdump style |
| `-r` | `reverse` | `BOOLEAN` | Reverse operation: convert hexdump into binary |
| `-s` | `seek` | `STRING` | Start at <seek> bytes offset |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `file` | `STRING` | `false` | Input file path (omit for stdin) |
