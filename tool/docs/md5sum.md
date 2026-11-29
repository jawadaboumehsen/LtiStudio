# Md5sum Tool Reference

## Metadata
- **Executable**: `md5sum`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `21968db5562ce701ba4a652264118949f325eaa2beea252111543b301bda24bf`

## Commands
### `execute`
Compute and check MD5 message digests

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-c` | `check` | `BOOLEAN` | Read MD5 sums from files and check them |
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
