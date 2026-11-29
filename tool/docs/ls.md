# Ls Tool Reference

## Metadata
- **Executable**: `ls`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2726eb35864608ff34969fbf45ef4afcbba95eefed5ce5653c9c0124c4cd26cf`

## Commands
### `execute`
List directory contents

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-d` | `directory` | `BOOLEAN` | List directories themselves, not their contents |
| `-l` | `longFormat` | `BOOLEAN` | Use a long listing format |
| `-1` | `onePerLine` | `BOOLEAN` | List one file per line |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Paths to list |

## Compatibility and Quirks
### Explicit Exclusions
- --all
- --almost-all
- --author
- --block-size
- --classify
- --color
- --context
- --dereference
- --dereference-command-line
- --dereference-command-line-symlink-to-dir
- --directory
- --dired
- --escape
- --file-type
- --format
- --full-time
- --group-directories-first
- --hide
- --hide-control-chars
- --human-readable
- --hyperlink
- --ignore
- --ignore-backups
- --indicator-style
- --inode
- --kibibytes
- --literal
- --no-group
- --numeric-uid-gid
- --quote-name
- --quoting-style
- --recursive
- --reverse
- --show-control-chars
- --si
- --size
- --sort
- --tabsize
- --time
- --time-style
- --width
- --zero
- -A
- -B
- -D
- -F
- -G
- -H
- -I
- -L
- -N
- -Q
- -R
- -T
- -Z
- -a
- -b
- -d
- -i
- -k
- -n
- -p
- -q
- -r
- -s
- -w
