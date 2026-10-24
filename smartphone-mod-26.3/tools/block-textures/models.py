import json, sys
OUT = sys.argv[1]
def faces(tex, uv=None, only=None, cull=False):
    d = {}
    for f in (only or ['north', 'south', 'east', 'west', 'up', 'down']):
        e = {"texture": tex}
        if uv and f in uv: e["uv"] = uv[f]
        d[f] = e
    return d
def el(frm, to, fc, light=None, rot=None, shade=True):
    e = {"from": frm, "to": to, "faces": fc}
    if light: e["light_emission"] = light
    if rot: e["rotation"] = rot
    if not shade: e["shade"] = False
    return e

atm = {
  "parent": "minecraft:block/block",
  "ambientocclusion": False,
  "textures": {"particle": "smartphone:block/atm_side", "side": "smartphone:block/atm_side", "trim": "smartphone:block/atm_trim",
               "lower": "smartphone:block/atm_lower", "keypad": "smartphone:block/atm_keypad", "screen": "smartphone:block/atm_screen",
               "header": "smartphone:block/atm_header", "accent": "smartphone:block/atm_accent"},
  "elements": [
    el([0, 0, 2], [16, 1, 16], faces("#trim", {"north": [0, 0, 16, 1], "south": [0, 0, 16, 1], "east": [0, 0, 14, 1], "west": [0, 0, 14, 1], "up": [0, 2, 16, 16], "down": [0, 2, 16, 16]})),
    el([1, 1, 4], [15, 16, 16], {**faces("#side", {"east": [0, 1, 12, 16], "west": [4, 1, 16, 16], "south": [1, 1, 15, 16]}, ['south', 'east', 'west']),
                                 "north": {"texture": "#lower", "uv": [1, 0, 15, 15]}}),
    el([2, 15, 0.5], [14, 16.5, 4.5], {**faces("#trim", {"north": [2, 0, 14, 1.5], "east": [0, 0, 4, 1.5], "west": [0, 0, 4, 1.5], "down": [2, 0, 14, 4]}, ['north', 'east', 'west', 'down']),
                                     "up": {"texture": "#keypad", "uv": [0, 0, 12, 4]}},
       rot={"origin": [8, 16.5, 4.5], "axis": "x", "angle": -22.5}),
    el([1, 16, 4], [15, 29, 16], {**faces("#side", {"east": [0, 2, 12, 15], "west": [4, 2, 16, 15], "south": [1, 2, 15, 15]}, ['south', 'east', 'west']),
                                  "north": {"texture": "#side", "uv": [1, 2, 15, 15]}}),
    el([2, 18, 3.4], [14, 27, 4], {"north": {"texture": "#screen", "uv": [0, 0, 12, 9]}}, light=13),
    el([0.5, 29, 1.5], [15.5, 30, 16], faces("#trim", {"north": [0, 0, 15, 1], "south": [0, 0, 15, 1], "east": [0, 0, 14.5, 1], "west": [0, 0, 14.5, 1], "up": [0, 1, 15, 15.5], "down": [0, 1, 15, 15.5]})),
    el([1, 30, 3], [15, 32, 16], {**faces("#side", {"east": [0, 0, 13, 2], "west": [0, 0, 13, 2], "south": [1, 0, 15, 2], "up": [1, 3, 15, 16]}, ['south', 'east', 'west', 'up']),
                                  "north": {"texture": "#header", "uv": [0, 0, 14, 2]}}, light=11),
    el([0.6, 1.5, 3.4], [1.2, 29, 4.2], faces("#accent", {"north": [0, 0, 0.6, 16], "west": [0, 0, 0.8, 16], "east": [0, 0, 0.8, 16]}, ['north', 'west', 'east']), light=15),
    el([14.8, 1.5, 3.4], [15.4, 29, 4.2], faces("#accent", {"north": [0, 0, 0.6, 16], "west": [0, 0, 0.8, 16], "east": [0, 0, 0.8, 16]}, ['north', 'west', 'east']), light=15),
  ]
}
hub = {
  "parent": "minecraft:block/block",
  "textures": {"particle": "smartphone:block/hub_frame", "frame": "smartphone:block/hub_frame", "side": "smartphone:block/hub_side",
               "top": "smartphone:block/hub_top", "display": "smartphone:block/hub_display", "beacon": "smartphone:block/hub_beacon"},
  "elements": [
    el([1, 1, 1], [15, 15, 15.9], {"north": {"texture": "#display", "uv": [0, 0, 14, 14]}}, light=9),
    el([0, 15, 0], [16, 16, 16], {**faces("#frame", {"north": [0, 0, 16, 1], "south": [0, 0, 16, 1], "east": [0, 0, 16, 1], "west": [0, 0, 16, 1], "down": [0, 0, 16, 16]}, ['north', 'south', 'east', 'west', 'down']),
                                  "up": {"texture": "#top", "cullface": "up"}}),
    el([0, 0, 0], [16, 1, 16], {**faces("#frame", {"north": [0, 15, 16, 16], "south": [0, 15, 16, 16], "east": [0, 15, 16, 16], "west": [0, 15, 16, 16], "up": [0, 0, 16, 16]}, ['north', 'south', 'east', 'west', 'up']),
                                "down": {"texture": "#frame", "cullface": "down"}}),
    el([0, 1, 0], [1, 15, 16], {"north": {"texture": "#frame", "uv": [15, 1, 16, 15]}, "east": {"texture": "#frame", "uv": [0, 1, 16, 15]},
                                "west": {"texture": "#side", "uv": [0, 1, 16, 15], "cullface": "west"}, "south": {"texture": "#frame", "uv": [0, 1, 1, 15]}}),
    el([15, 1, 0], [16, 15, 16], {"north": {"texture": "#frame", "uv": [0, 1, 1, 15]}, "west": {"texture": "#frame", "uv": [0, 1, 16, 15]},
                                  "east": {"texture": "#side", "uv": [0, 1, 16, 15], "cullface": "east"}, "south": {"texture": "#frame", "uv": [15, 1, 16, 15]}}),
    el([1, 1, 15], [15, 15, 16], {"south": {"texture": "#side", "uv": [1, 1, 15, 15], "cullface": "south"}}),
    el([6, 16, 6], [10, 16.25, 10], faces("#beacon", None, ['north', 'south', 'east', 'west', 'up']), light=13),
  ]
}
json.dump(atm, open(f"{OUT}/atm.json", "w"), indent=1)
json.dump(hub, open(f"{OUT}/storage_hub.json", "w"), indent=1)
print("ok")
