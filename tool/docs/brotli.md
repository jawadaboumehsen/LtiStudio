# Brotli Tool Reference

## Metadata
- **Executable**: `brotli`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `027fe8a47516b96dc2e19bc99f4fe3168e10a9155bc11455dabc9e2c5a9d117d`

## Commands
### `execute`
Compress or decompress brotli archives

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `decompress` | `BOOLEAN` | Decompress |
| `-f` | `force` | `BOOLEAN` | Force output file overwrite |
| `-o` | `output` | `STRING` | Output file path |
| `--quality=` | `quality` | `STRING` | Compression level (0-11) |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `inputFile` | `STRING` | `true` | Input file path |

## Compatibility and Quirks
### Explicit Exclusions
- --best
- --decompress
- --force
- --keep
- --large_window
- --no-copy-stat
- --rm
- --squash
- --stdout
- --test
- --verbose
- -V
- -Z
- -c
- -d
- -f
- -j
- -k
- -n
- -s
- -t
- -v
