# Test Tool Reference

## Metadata
- **Executable**: `test`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `f789529392eab055ddbd6d4e3f44f6499ce7706ed623078c704406bc9f085b53`

## Commands
### `execute`
Check file types and compare values

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `directory` | `STRING` | File exists and is a directory |
| `-x` | `executable` | `STRING` | File exists and execute permission is granted |
| `-e` | `exists` | `STRING` | File exists |
| `-s` | `nonEmpty` | `STRING` | File exists and has a size greater than zero |
| `-n` | `nonZeroString` | `STRING` | String length is nonzero |
| `-r` | `readable` | `STRING` | File exists and read permission is granted |
| `-f` | `regularFile` | `STRING` | File exists and is a regular file |
| `-z` | `zeroString` | `STRING` | String length is zero |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `operands` | `STRING` | `false` | Additional expression operands |
