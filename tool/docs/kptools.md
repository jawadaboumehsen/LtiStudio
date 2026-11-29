# Kptools Tool Reference

## Metadata
- **Executable**: `kptools`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `6b9a56ac7db12ae1b76e6580ee52784019d6766453505d491a1ae39263205956`

## Commands
### `execute`
KernelPatch kernel image patching and inspection utility

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-i` | `image` | `STRING` | Kernel image path |
| `-k` | `kpimg` | `STRING` | KernelPatch kpimg path |
| `-l` | `list` | `BOOLEAN` | Print all patch information of kernel image |
| `-o` | `output` | `STRING` | Patched output image path |
| `-p` | `patch` | `BOOLEAN` | Patch or update kernel image |
| `--skey-fd` | `skeyFd` | `STRING` | Read superkey from file descriptor |
| `-s` | `superKey` | `STRING` | Set superkey string |
| `-u` | `unpatch` | `BOOLEAN` | Unpatch patched kernel image |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `positionalArgs` | `STRING` | `false` | Additional operands |

## Compatibility and Quirks
### Explicit Exclusions
- --embed-extra-path
- --embeded-extra-name
- --extra-args
- --extra-detach
- --extra-event
- --extra-name
- --extra-type
- --image
- --kpatch
- --kpimg
- --out
- --root-skey
- --root-skey-fd
- --show-secrets
- --skey
- --skey-fd
- -A
- -D
- -E
- -K
- -M
- -N
- -S
- -T
- -V
- -i
- -k
- -o
- -s
