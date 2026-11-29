# Split Tool Reference

## Metadata
- **Executable**: `split`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `5f9cc578c48bce4f13a1edbc3bec537308387680b94078723049c9a2b4818bc1`

## Commands
### `execute`
Split a file into fixed-size pieces

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-b` | `bytes` | `STRING` | Put SIZE bytes per output file |
| `-d` | `numericSuffixes` | `BOOLEAN` | Use numeric suffixes starting at 0 |
| `-a` | `suffixLength` | `STRING` | Generate suffixes of length N |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `inputFile` | `STRING` | `true` | Input file path |
| `prefix` | `STRING` | `false` | Output file prefix path |

## Compatibility and Quirks
### Explicit Exclusions
- --additional-suffix
- --bytes
- --elide-empty-files
- --filter
- --hex-suffixes
- --line-bytes
- --lines
- --number
- --numeric-suffixes
- --separator
- --suffix-length
- --unbuffered
- --verbose
- -C
- -a
- -b
- -e
- -l
- -n
- -t
- -u
