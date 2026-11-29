# Fakeroot Tool Reference

## Metadata
- **Executable**: `fakeroot`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2a63bcb741daf36f2859bb9fa6559b7e68edb5af7ac22a85ca8b0607f94a1a15`

## Commands
### `execute`
Run a command in a fake root environment for file manipulation

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of fakeroot options |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `wrappedCommand` | `STRING` | `true` | Wrapped executable path or name |
| `wrappedArgs` | `STRING` | `false` | Arguments for wrapped command |
