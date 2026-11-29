# Git Tool Reference

## Metadata
- **Executable**: `git`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `300s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `eb54b535467e0975c1284d4c4d08eea779aeb248a5d34b02e2ee171382e22201`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-C` | `changeDir` | `STRING` | Run as if git was started in path |
| `-c` | `config` | `STRING` | Pass a configuration parameter (name=value) |
| `--git-dir=` | `gitDir` | `STRING` | Set the path to the repository (.git) |

## Commands
### `checkout`
Switch branches or restore working tree files

- **Subcommand argv path**: `checkout`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-q` | `quiet` | `BOOLEAN` | Suppress feedback messages |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `target` | `STRING` | `false` | Branch, commit, or ref to check out |

### `clone`
Clone a repository

- **Subcommand argv path**: `clone`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--filter=` | `filter` | `STRING` | Object filtering specification (e.g. blob:none) |
| `--mirror` | `mirror` | `BOOLEAN` | Set up a mirror of the source repository |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `repoUrl` | `STRING` | `true` | Source repository URL or path |
| `directory` | `STRING` | `false` | Destination directory path |

### `config`
Get and set repository or global options

- **Subcommand argv path**: `config`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `file` | `STRING` | Use the given config file |
| `--get-regexp` | `getRegexp` | `BOOLEAN` | Get values matching regexp |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `configArgs` | `STRING` | `false` | Config key/regex arguments |

### `fetch`
Download objects and refs from another repository

- **Subcommand argv path**: `fetch`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--depth` | `depth` | `STRING` | Limit fetching to specified number of commits |
| `-q` | `quiet` | `BOOLEAN` | Suppress progress output |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `repoUrl` | `STRING` | `false` | Remote repository or URL |
| `refspecs` | `STRING` | `false` | Refspecs to fetch |

### `init`
Create an empty Git repository

- **Subcommand argv path**: `init`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-q` | `quiet` | `BOOLEAN` | Only print error and warning messages |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `directory` | `STRING` | `false` | Target directory |

### `lsRemote`
List references in a remote repository

- **Subcommand argv path**: `ls-remote`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--heads` | `heads` | `BOOLEAN` | Limit to only refs/heads |
| `--tags` | `tags` | `BOOLEAN` | Limit to only refs/tags |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `repoUrl` | `STRING` | `true` | Repository URL |
| `refs` | `STRING` | `false` | Optional patterns |

### `lsTree`
List the contents of a tree object

- **Subcommand argv path**: `ls-tree`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-r` | `recursive` | `BOOLEAN` | Recurse into sub-trees |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `treeIsh` | `STRING` | `true` | Tree-ish revision |
| `paths` | `STRING` | `false` | Optional paths inside tree |

### `remoteSetUrl`
Changes URLs for the remote

- **Subcommand argv path**: `remote set-url`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `remoteName` | `STRING` | `true` | Remote name (e.g. origin) |
| `newUrl` | `STRING` | `true` | New remote URL |

### `revParse`
Pick out and massage parameters

- **Subcommand argv path**: `rev-parse`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--absolute-git-dir` | `absoluteGitDir` | `BOOLEAN` | Show canonical path of the git directory |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `revs` | `STRING` | `false` | Revision expressions |

### `submoduleInit`
Initialize submodules

- **Subcommand argv path**: `submodule init`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Submodule paths |

### `submoduleSync`
Synchronize submodules remote URL configuration

- **Subcommand argv path**: `submodule sync`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options |
| `--recursive` | `recursive` | `BOOLEAN` | Traverse submodules recursively |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Submodule paths |

### `submoduleUpdate`
Update registered submodules

- **Subcommand argv path**: `submodule update`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--depth` | `depth` | `STRING` | Create shallow clone with depth |
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options |
| `--init` | `init` | `BOOLEAN` | Initialize uninitialized submodules |
| `--recursive` | `recursive` | `BOOLEAN` | Traverse submodules recursively |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Submodule paths |

### `worktreeAdd`
Create a linked working tree

- **Subcommand argv path**: `worktree add`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--detach` | `detach` | `BOOLEAN` | Detach HEAD at named commit |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `path` | `STRING` | `true` | Path for new worktree |
| `commitIsh` | `STRING` | `false` | Commit or branch to check out |

### `worktreePrune`
Prune working tree information

- **Subcommand argv path**: `worktree prune`
