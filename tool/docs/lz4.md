# Lz4 Tool Reference

## Metadata
- **Executable**: `lz4`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `87c0d5d060fd36c685b98a38611b7bd6c4614d40b36d29be84edcd6c173f8160`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-B6` | `blockSize6` | `BOOLEAN` | Block size 6 (1 MiB) |
| `--content-size` | `contentSize` | `BOOLEAN` | Store original size in frame header |
| `-d` | `decompress` | `BOOLEAN` | Decompress input file |
| `-dc` | `decompressStdout` | `BOOLEAN` | Decompress and write to standard output |
| `--favor-decSpeed` | `favorDecSpeed` | `BOOLEAN` | Optimize compressed output for decompression speed |
| `-f` | `force` | `BOOLEAN` | Overwrite destination file without prompting |
| `-l` | `legacy` | `BOOLEAN` | Use legacy LZ4 format |
| `-12` | `level12` | `BOOLEAN` | Compression level 12 |
| `-c` | `stdout` | `BOOLEAN` | Write output to standard output |

## Commands
### `execute`
Compress or decompress LZ4 files

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Input and optional output file paths |
