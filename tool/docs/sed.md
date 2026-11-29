# Sed Tool Reference

## Metadata
- **Executable**: `sed`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `23f70dd6496d75419823039e1cebf95a2fd0508c6dfec72ac2352f7e08391dd5`

## Commands
### `execute`
Stream editor for filtering and transforming text

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-i` | `inPlace` | `BOOLEAN` | Edit files in place |
| `-n` | `quiet` | `BOOLEAN` | Suppress automatic printing of pattern space |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `script` | `STRING` | `true` | Sed script expression |
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --debug
- --follow-symlinks
- --null-data
- --posix
- --quiet
- --sandbox
- --separate
- --unbuffered
- -n
- -s
- -u
- -z
