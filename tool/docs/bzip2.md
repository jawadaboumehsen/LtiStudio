# Bzip2 Tool Reference

## Metadata
- **Executable**: `bzip2`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `909769e6f36ab54e52f1099d59aec0e8d2f27b8c53f95c63429f5c571e027ada`

## Commands
### `execute`
Compress or decompress bzip2 files

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `decompress` | `BOOLEAN` | Force decompression |
| `-f` | `force` | `BOOLEAN` | Overwrite existing output files |
| `-k` | `keep` | `BOOLEAN` | Keep input files |
| `-c` | `stdout` | `BOOLEAN` | Output to standard out |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --best
- --fast
