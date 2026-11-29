# Gzip Tool Reference

## Metadata
- **Executable**: `gzip`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `afea077ce127d4fa9ad410d3066ba2b54dea19c0b44f04adf56c72d5f7b7a9bb`

## Commands
### `execute`
Compress or expand files in gzip format

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-9nc` | `bestNoNameStdout` | `BOOLEAN` | Best compression without filename/timestamp, write to stdout |
| `-d` | `decompress` | `BOOLEAN` | Decompress |
| `-dc` | `decompressStdout` | `BOOLEAN` | Decompress and write to stdout |
| `-f` | `force` | `BOOLEAN` | Force overwrite |
| `-c` | `stdout` | `BOOLEAN` | Write output on standard output |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --best
- --decompress
- --fast
- --force
- --keep
- --license
- --list
- --name
- --no-name
- --quiet
- --recursive
- --rsyncable
- --stdout
- --suffix
- --synchronous
- --test
- --verbose
- -1
- -9
- -L
- -N
- -S
- -V
- -c
- -d
- -f
- -k
- -l
- -n
- -q
- -r
- -t
- -v
