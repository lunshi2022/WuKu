# Third-Party Notices

无酷 (WuKu) includes the following third-party components and derived assets.

## Lucide icons (ISC License)

The app renders icons through the `mochi-icons` dependency (Lucide 1.86.0), and `CtIconSet.kt` wraps those vectors. Lucide ([lucide.dev](https://lucide.dev/), https://github.com/lucide-icons/lucide) is licensed under the ISC License:

```
ISC License

Copyright (c) for portions of Lucide are held by Cole Bemis 2013-2022 as part of Feather (MIT).
All other copyright (c) for Lucide are held by Lucide Contributors 2022.

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.
```

## AndroidX / Jetpack Compose / Media3 (Apache License 2.0)

Licensed under the Apache License, Version 2.0. See https://www.apache.org/licenses/LICENSE-2.0.

## Kyant Backdrop / Capsule (Apache License 2.0)

- `io.github.kyant0:backdrop:2.0.2`
- `io.github.kyant0:capsule:2.1.3` (used for continuous rounded corners in `CtShapes`)

Licensed under the Apache License, Version 2.0. See https://www.apache.org/licenses/LICENSE-2.0.

## Mochi Compose (Apache License 2.0)

- `io.github.feice11:mochi-compose:0.7.0` — https://github.com/feice11/mochi-compose
- `io.github.feice11:mochi-icons:0.7.0` — https://github.com/feice11/mochi-compose (Lucide 1.86.0 icon set, ISC License, Copyright (c) Lucide Contributors)
- Copyright 2026, mochi-compose contributors
- Bundled as unmodified Maven dependencies (components, effects, motion, and the full icon pack, adapted to 无酷's warm palette in `MochiBridge.kt`). Their source, shaders, fonts, and demo assets are not copied into this repository.

Licensed under the Apache License, Version 2.0. See https://www.apache.org/licenses/LICENSE-2.0. The `mochi-icons` vector data derives from Lucide (https://lucide.dev), licensed under the ISC License.

## kotlinx.collections.immutable (Apache License 2.0)

- `org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2` (transitive/required by Mochi Compose APIs)

Licensed under the Apache License, Version 2.0. See https://www.apache.org/licenses/LICENSE-2.0.

## KuGouMusicApi (MIT License)

Protocol references derive from [MakcRe/KuGouMusicApi](https://github.com/MakcRe/KuGouMusicApi) (MIT, fixed commit `083ec6b189037e35ec402830fa3d31d7089c85fb`). See `server/vendor/kugou-api/LICENSE` and `UPSTREAM_COMMIT.txt`.

## Reference projects

Projects listed in `docs/reference-survey-2026-12-19.md` and `docs/ui-ceiling-plan-2026-12-26.md` were used only as behavioral/design references; no source code, binaries, assets, fonts, icons, or brand assets from them are copied unless explicitly attributed above. `mochi-compose` is used as the unmodified Maven dependency attributed above; its source, glass shaders, fonts, icons, and demo assets are not copied into this repository.
