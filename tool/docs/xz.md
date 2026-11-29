# Xz Tool Reference

## Metadata
- **Executable**: `xz`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `9e38d1c49a0817d6c73e49b912a99baf88b8880da472289b43d3e2adfb2b522e`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--check=` | `check` | `STRING` | Integrity check type (none, crc32, crc64, sha256) |
| `-d` | `decompress` | `BOOLEAN` | Force decompression |
| `-dc` | `decompressStdout` | `BOOLEAN` | Decompress and write to standard output |
| `-f` | `force` | `BOOLEAN` | Force overwrite of output file |
| `-k` | `keep` | `BOOLEAN` | Keep input files |
| `-c` | `stdout` | `BOOLEAN` | Write to standard output and do not delete input |

## Commands
### `execute`
Compress or decompress .xz files

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --compress
- --decompress
- --extreme
- --force
- --keep
- --list
- --long-help
- --quiet
- --stdout
- --test
- --threads
- --verbose
- -H
- -T
- -V
- -e
- -l
- -q
- -t
- -v
- -z
