# nameplate

- Mixin `EntityRenderer.renderNameTag`: HEAD cancel + `Font.DisplayMode.SEE_THROUGH` redirect.
- Hidden: player, not WarForge teammate, not (`<= range` from the eyes && crosshair on them && no block between). `serverconfig/wflib/nameplate.toml`, synced: `range` 4, `aim` true. WarForge absent => everybody is a stranger.
- SEE_THROUGH: teammate, or `crosshair-over && covered <= 3 blocks above head && LOS clear`.
- WarForge present: same decision pushed through `WarforgeClientApi.setNameplatePolicy` at `FMLClientSetupEvent`.
- Moved from wfcore `NamePlateVisibility`/`NamePlateMixin`.
