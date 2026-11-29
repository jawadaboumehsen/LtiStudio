# Df Tool Reference

## Metadata
- **Executable**: `df`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `83dbe7428a5c042b6199c2ee147684fa578b71e9fd4b83e7d1bdb03b9510bba8`

## Commands
### `execute`
Report file system disk space usage

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-B1` | `bytesBlockSize` | `BOOLEAN` | Scale sizes by 1 byte |
| `--output=` | `output` | `STRING` | Use the output format defined by FIELD_LIST |
| `-Pk` | `posixKilobytes` | `BOOLEAN` | Use POSIX output format in 1024-byte blocks |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Filesystem or file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --all
- --block-size
- --exclude-type
- --human-readable
- --inodes
- --local
- --no-sync
- --output
- --portability
- --print-type
- --si
- --sync
- --total
- --type
- -B
- -H
- -P
- -T
- -a
- -i
- -l
- -t
- -x
