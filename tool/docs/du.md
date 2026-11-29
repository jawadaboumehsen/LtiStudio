# Du Tool Reference

## Metadata
- **Executable**: `du`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `872ef616defa9ecfc93c50a8da5d6144b4dfc93378882ad82198369433bd16c1`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--apparent-size` | `apparentSize` | `BOOLEAN` | Print apparent sizes rather than disk usage |
| `-sb` | `sizeBytes` | `BOOLEAN` | Summarize total size in bytes |

## Commands
### `execute`
Estimate file space usage

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Paths to measure |

## Compatibility and Quirks
### Explicit Exclusions
- --all
- --block-size
- --bytes
- --count-links
- --dereference
- --dereference-args
- --exclude
- --exclude-from
- --files0-from
- --human-readable
- --inodes
- --max-depth
- --no-dereference
- --null
- --one-file-system
- --separate-dirs
- --si
- --summarize
- --threshold
- --time
- --time-style
- --total
- -0
- -B
- -D
- -L
- -P
- -S
- -X
- -a
- -b
- -c
- -d
- -l
- -s
- -t
- -x
