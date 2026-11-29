# Rm Tool Reference

## Metadata
- **Executable**: `rm`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `78721a1709e77e74163f73067cef7049496463325adb300f4b7fd6155fca1c62`

## Commands
### `execute`
Remove files or directories

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before paths |
| `-f` | `force` | `BOOLEAN` | Ignore nonexistent files and never prompt |
| `-r` | `recursive` | `BOOLEAN` | Remove directories and their contents recursively |
| `-rf` | `recursiveForce` | `BOOLEAN` | Remove directories recursively and ignore nonexistent files |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Paths to remove |

## Compatibility and Quirks
### Explicit Exclusions
- --dir
- --force
- --interactive
- --no-preserve-root
- --one-file-system
- --preserve-root
- --verbose
- -d
- -f
- -v
