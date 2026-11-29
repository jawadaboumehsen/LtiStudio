# Truncate Tool Reference

## Metadata
- **Executable**: `truncate`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `e6ec904a5419d3cf75b44f889e710f04bc31ee542b60d0127f440cbc6b4616f0`

## Commands
### `execute`
Shrink or extend the size of a file to the specified size

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-s` | `size` | `STRING` | Set or adjust file size by SIZE bytes |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Target file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --io-blocks
- --no-create
- --reference
- --size
- -c
- -o
- -r
- -s
