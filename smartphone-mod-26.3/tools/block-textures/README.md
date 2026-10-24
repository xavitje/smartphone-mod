# Block textures (ATM, Storage Hub)

Generators for the 2.8 block textures (128 px per side, 8 px per model unit) and models.

- `tex3.py <out-dir> <font-dir>`: writes the ATM and hub textures into `<out-dir>`. `<font-dir>/fonts/figtree-600.ttf` and `figtree-700.ttf`
  must exist (Figtree, SIL OFL; the mod ships them in `assets/smartphone/font/`). Live values (balance, clock, item icons, counts,
  labels) are not baked in: `AtmRenderer` and `StorageHubRenderer` draw them.
- `models.py <out-dir>`: writes `atm.json` and `storage_hub.json`. The ATM's hand/ground `display` transforms were added afterwards
  in the resource file itself; copy them over if you regenerate.
- `icon_atm.py <file>`: the 64 px inventory icon of the ATM.

Requires Python 3 with Pillow.
