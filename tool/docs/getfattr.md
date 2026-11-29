# Getfattr Tool Reference

## Metadata
- **Executable**: `getfattr`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `295320e8cfb36775fcd581a59d6fbdcd8493d1cd4724bd88f100daf02f6d14ef`

## Commands
### `execute`
Get extended attributes of filesystem objects

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--absolute-names` | `absoluteNames` | `BOOLEAN` | Do not strip leading slash characters |
| `-n` | `attrName` | `STRING` | Dump the value of the named extended attribute |
| `-e` | `encoding` | `STRING` | Encode values after retrieving them (text, hex, base64) |
| `-h` | `noDereference` | `BOOLEAN` | Do not dereference symbolic links |
| `-R` | `recursive` | `BOOLEAN` | List attributes of all files and directories recursively |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Target file or directory paths |

## Compatibility and Quirks
### Explicit Exclusions
- --absolute-names
- --dump
- --encoding
- --logical
- --match
- --name
- --no-dereference
- --one-file-system
- --only-values
- --recursive
- -L
- -R
- -d
- -e
- -m
- -n
