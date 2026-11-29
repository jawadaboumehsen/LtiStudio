# Chmod Tool Reference

## Metadata
- **Executable**: `chmod`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `636dc2e0792244a537121ec10b6e140797cb8d27d231f5c1d025148d1b0c6fc8`

## Commands
### `execute`
Change file mode bits

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--reference=` | `reference` | `STRING` | Use RFILE's mode instead of MODE values |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `mode` | `STRING` | `false` | Numeric or symbolic mode (omit when using --reference) |
| `files` | `STRING` | `false` | Target file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --changes
- --no-preserve-root
- --preserve-root
- --recursive
- --reference
- --silent
- --verbose
- -R
- -c
- -f
- -v
