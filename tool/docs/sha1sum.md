# Sha1sum Tool Reference

## Metadata
- **Executable**: `sha1sum`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `47b1f603c9ff71d4c0c9d0d9ad13bd42fe9a237486575740b45ec4efde4f26fd`

## Commands
### `execute`
Compute and check SHA-1 message digests

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-c` | `check` | `BOOLEAN` | Read SHA-1 sums from files and check them |
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before file paths |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --binary
- --check
- --ignore-missing
- --quiet
- --status
- --strict
- --tag
- --text
- --warn
- --zero
- -b
- -c
- -t
- -w
- -z
