---
title: Writing articles
summary: Markdown files in a resource pack or mod. Front matter, links, images, item bindings.
icon: minecraft:writable_book
keywords: [wiki, markdown, resource pack, front matter, modding]
---
# Writing articles

An article is a file `assets/<namespace>/wiki/<path>.md`. Its id is `<namespace>:<path>`. Resource packs add, replace and extend articles; `F3+T` reloads them.

## Front matter

```
---
title: Shown in the list
summary: One line under the title
icon: minecraft:book        # item id, or a .png texture id
items: [mymod:gizmo, "#c:ingots"]
keywords: [synonyms, for, search]
priority: 10                # higher first
hidden: false               # true = reachable by links and bindings only
---
```

All keys optional. Missing `title` = first heading; missing `summary` = first paragraph; missing `icon` = first bound item.

## Text

**bold**, *italic*, ~~strike~~, `code` and [links](../pda.md). Line break with two spaces or `<br>`.

> Block quotes are dimmed and ruled.

1. Ordered lists
2. Numbered from the first number
   - nested bullets
   - work too

- [x] Task lists
- [ ] with check boxes

---

## Tables

| key | meaning |
|:---|---:|
| left | right |
| `code` | **bold** |

## Links

| form | target |
|---|---|
| `[x](pda.md)` | article in the same folder, `.md` optional |
| `[x](../pda.md)` | parent folder |
| `[x](/pda.md)` | namespace root |
| `[x](othermod:path)` | another namespace |
| `[x](#links)` | heading in this article |
| `[x](pda.md#apps)` | heading in another |

Broken links are drawn red.

## Images

![item icon](item:minecraft:diamond) inline item icons with `item:<id>`.

`![alt](textures/foo.png)` is relative to this article's folder under `wiki/`; `![alt](/img/foo.png)` from `wiki/`; `![alt](ns:textures/gui/foo.png)` any texture. Wider than the page => scaled down.

## Tutorials

`![fallback text](tutorial:<ns>:<path>)` on its own line embeds a player for `assets/<ns>/tutorials/<path>.json`, reloaded by `F3+T`.

```
{
  "title": "Name",
  "size": [5, 4, 5],
  "floor": ["minecraft:stone", "minecraft:andesite"],
  "camera": {"yaw": 35, "pitch": 28, "zoom": 1, "focus": [2.5, 1, 2.5]},
  "steps": [{"title": "Step", "actions": [
    {"do": "set", "at": [2, 0, 2], "block": "minecraft:furnace[facing=south]"},
    {"do": "wait"},
    {"do": "text", "text": "Shown beside the block", "at": [2.5, 0.5, 2.5]}
  ]}]
}
```

Actions of a step start together; `wait` holds the following ones. A step ends when everything it started has. Times are ticks. `text`, titles: literal or language key.

| `do` | keys (*optional*) |
|---|---|
| `wait` | *ticks*; without it, until everything running ends |
| `set` | `at`, or `from` + `to`; `block`; *nbt, drop, stagger* |
| `structure` | `id` of a structure file `tutorials/<path>.nbt`; *at, drop, stagger* |
| `text` | `text`; *at* (without it: subtitle), *ticks* |
| `input` | `key` (key mapping, `key.use`); *text, at, item, sneak, ticks* |
| `outline` | `at`, or `from` + `to`; *color* `"#RRGGBB"`, *ticks* |
| `line` | `from`, `to` (fractions allowed): a shot's path; *color, ticks* |
| `camera` | *yaw, pitch, zoom, focus, ticks*; left out = unchanged |
| `entity` | `id`, `type`, `at`; *yaw, nbt, tick* (`true`: runs its own client ticks); `minecraft:player` works, dressed through `nbt` |
| `item` | `id`, `item`, `at`; *yaw, scale* |
| `model` | `id`, `model` (`.glb`), `at`; *yaw, scale* |
| `sound` | `sound`; *volume, pitch, ticks* (loops that long) |
| `move` | `id`; *at, yaw, ticks* |
| `remove` | `id` |

`id` names the actor for `move` and `remove`. A mistake skips the tutorial and names the step and action in the log.

```
code blocks are monospaced
and never wrap words
```
