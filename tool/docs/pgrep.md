# Pgrep Tool Reference

## Metadata
- **Executable**: `pgrep`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `8e1a7f00f33b9447e24835307cef71800677a2fe2975c8a1632b613109816b52`

## Commands
### `execute`
Look up processes based on name or command line

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `full` | `BOOLEAN` | Match pattern against full command line |
| `-n` | `newest` | `BOOLEAN` | Select only the most recently started matching process |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `pattern` | `STRING` | `true` | Process match pattern |

## Compatibility and Quirks
### Explicit Exclusions
- --cgroup
- --count
- --delimiter
- --euid
- --exact
- --full
- --group
- --ignore-ancestors
- --ignore-case
- --inverse
- --lightweight
- --list-full
- --list-name
- --logpidfile
- --newest
- --ns
- --nslist
- --older
- --oldest
- --parent
- --pgroup
- --pidfile
- --runstates
- --session
- --signal
- --terminal
- --uid
- -A
- -F
- -G
- -L
- -O
- -P
- -U
- -V
- -a
- -c
- -d
- -f
- -g
- -i
- -l
- -n
- -o
- -r
- -s
- -t
- -u
- -v
- -w
- -x
