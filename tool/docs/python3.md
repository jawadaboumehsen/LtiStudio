# Python3 Tool Reference

## Metadata
- **Executable**: `python3`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `e50d468e8b0adfb05733f5b87b3cff34829c4a8c1aea50c865aa8bdfe4bb150f`

## Commands
### `execute`
Run Python 3 interpreter or script

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-c` | `command` | `STRING` | Execute Python code string |
| `-I` | `isolated` | `BOOLEAN` | Isolate Python from user site and environment |
| `-m` | `module` | `STRING` | Run library module as script |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `scriptArgs` | `STRING` | `false` | Script path and arguments |
