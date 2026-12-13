# nameplate

- Mixin `EntityRenderer.renderNameTag`: HEAD cancel + `Font.DisplayMode.SEE_THROUGH` redirect.
- Hidden: player, `distance > 20`, not WarForge teammate; WarForge absent => never hidden.
- SEE_THROUGH: teammate, or `crosshair-over && covered <= 3 blocks above head && LOS clear`.
- WarForge present: same decision pushed through `WarforgeClientApi.setNameplatePolicy` at `FMLClientSetupEvent`.
- Moved from wfcore `NamePlateVisibility`/`NamePlateMixin`.
