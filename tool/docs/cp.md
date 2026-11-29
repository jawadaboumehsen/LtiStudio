# Cp Tool Reference

## Metadata
- **Executable**: `cp`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `95cdd604fdf0a292e349d27d1a80170ca0913bd3bbd9d2c0fcfc6c8adaebe2f0`

## Commands
### `execute`
Copy files and directories

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-a` | `archive` | `BOOLEAN` | Archive mode (preserve attributes and links) |
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before positional paths |
| `-f` | `force` | `BOOLEAN` | Force overwrite existing destination |
| `--no-dereference` | `noDereference` | `BOOLEAN` | Never follow symbolic links in source |
| `-T` | `noTargetDirectory` | `BOOLEAN` | Treat destination as a normal file |
| `--preserve=` | `preserve` | `STRING` | Preserve specified attributes |
| `-r` | `recursive` | `BOOLEAN` | Copy directories recursively |
| `--remove-destination` | `removeDestination` | `BOOLEAN` | Remove each existing destination before opening it |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Source and destination paths |

## Compatibility and Quirks
### Explicit Exclusions
- --archive
- --attributes-only
- --backup
- --context
- --copy-contents
- --debug
- --dereference
- --force
- --interactive
- --link
- --no-clobber
- --no-dereference
- --no-preserve
- --no-target-directory
- --one-file-system
- --parents
- --preserve
- --reflink
- --remove-destination
- --sparse
- --strip-trailing-slashes
- --suffix
- --symbolic-link
- --target-directory
- --update
- --verbose
- -L
- -P
- -S
- -T
- -a
- -f
- -i
- -l
- -n
- -s
- -t
- -v
- -x
