# Stat Tool Reference

## Metadata
- **Executable**: `stat`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `166809d4415b69e598e9ad20539e85223394cb7db38903b0b0a9104a13434739`

## Commands
### `execute`
Display file or filesystem status

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before file paths |
| `-c` | `format` | `STRING` | Use specified FORMAT instead of the default |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Target file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --cached
- --dereference
- --file-system
- --printf
- --terse
- -L
- -f
- -t
