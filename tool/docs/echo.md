# Echo Tool Reference

## Metadata
- **Executable**: `echo`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `5c63567e30e1e9c99aabecc1b87a3780b3c134e3854de88c4ed48bedab736bf7`

## Commands
### `execute`
Output text arguments

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-n` | `noNewline` | `BOOLEAN` | Do not output the trailing newline |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `textArgs` | `STRING` | `false` | Strings to output |
