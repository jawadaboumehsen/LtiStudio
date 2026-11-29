# Sha256sum Tool Reference

## Metadata
- **Executable**: `sha256sum`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `4d2db56c867e5324e0084c9e897f6360d37517de77ac96f2bd31494223d69a60`

## Commands
### `execute`
Compute and check SHA-256 message digests

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-c` | `check` | `BOOLEAN` | Read SHA-256 sums from files and check them |
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before file paths |
| `--status` | `status` | `BOOLEAN` | Don't output anything, status code shows success |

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
