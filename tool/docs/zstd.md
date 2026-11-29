# Zstd Tool Reference

## Metadata
- **Executable**: `zstd`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `7c5468b370f7c47eda07281e3437fafc568f95d10420051e3aa522709f9342c5`

## Commands
### `execute`
Compress or decompress .zst files

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `decompress` | `BOOLEAN` | Decompression |
| `-f` | `force` | `BOOLEAN` | Overwrite output without prompting |
| `-o` | `output` | `STRING` | Result stored into FILE |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --adapt
- --auto-threads
- --decompress
- --exclude-compressed
- --fast
- --filelist
- --force
- --format
- --keep
- --long
- --mmap-dict
- --no-dictID
- --output-dir-flat
- --output-dir-mirror
- --patch-from
- --priority
- --quiet
- --rm
- --rsyncable
- --single-thread
- --size-hint
- --stdout
- --stream-size
- --target-compressed-block-size
- --test
- --trace
- --ultra
- --verbose
- -H
- -V
- -c
- -d
- -f
- -k
- -q
- -v
