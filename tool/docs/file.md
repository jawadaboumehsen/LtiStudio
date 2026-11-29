# File Tool Reference

## Metadata
- **Executable**: `file`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `6741f44dde8e51309325c8bcf88ee16bc1e022985d584415680484c11ee89e0d`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-b` | `brief` | `BOOLEAN` | Do not prepend filenames to output lines |
| `--mime-type` | `mimeType` | `BOOLEAN` | Output the MIME type string |

## Commands
### `execute`
Determine file type

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `files` | `STRING` | `false` | Input file paths |

## Compatibility and Quirks
### Explicit Exclusions
- --apple
- --brief
- --checking-printout
- --compile
- --debug
- --dereference
- --exclude
- --exclude-quiet
- --extension
- --files-from
- --keep-going
- --list
- --magic-file
- --mime
- --mime-encoding
- --no-buffer
- --no-dereference
- --no-pad
- --no-sandbox
- --parameter
- --preserve-date
- --print0
- --raw
- --separator
- --special-files
- --uncompress
- --uncompress-noreport
- -0
- -C
- -F
- -L
- -N
- -P
- -S
- -Z
- -c
- -d
- -e
- -f
- -i
- -k
- -l
- -m
- -n
- -p
- -r
- -s
- -v
- -z
