# Cmp Tool Reference

## Metadata
- **Executable**: `cmp`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `b4589abb5222ad6aa4ef63ac31006766f99d1b82cdee30316349f3ad37b80189`

## Commands
### `execute`
Compare two files byte by byte

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-s` | `quiet` | `BOOLEAN` | Suppress all normal output |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `file1` | `STRING` | `true` | First file path |
| `file2` | `STRING` | `true` | Second file path |

## Compatibility and Quirks
### Explicit Exclusions
- --bytes
- --ignore-initial
- --print-bytes
- --quiet
- --verbose
- -b
- -i
- -l
- -n
- -s
- -v
