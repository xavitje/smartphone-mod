# Smartphone Plus – roadmap na 2.7.1 (concept, 22-10-2026)

Volledige versie met mockups: https://claude.ai/artifact/YQb3C4BgZJL97G6D62DAJs

## Lag bij parkour (gemeten)
- Mod per tick: idle ≈0,005 ms; run op baan met 300 checkpoints 0,1–0,3 ms; +8 camera's×25 koeien +0,1–0,2 ms (budget 50 ms).
- Parkourcode is vrijwel zeker niet de oorzaak. Eerst meten op de echte server met spark (`/spark profiler start --timeout 120` tijdens parkour, `/spark tps`, F3 fps/ping).
- Toch verbeteren: camera-opname alleen bij spelers in de buurt en 5×/s; camera's niet standaard chunks laten laden; marker-deeltjes via index per chunk; `/phone perf`.

## Blokken (concept in-game gerenderd)
- Pinautomaat: kiosk 2 blokken hoog (onder/boven), 128px-textures, scherm in Bank-app-stijl met echt saldo van de kijkende speler, emissive strips en BANK-lichtbak.
- Opslaghub: glazen display met top-9 echte items + aantallen (BER), aantal kisten, vulbalk; koelribben, ventilatiesleuven, statuspad bovenop.

## Telefoon
- Visueel: TTF-font op native resolutie, UI op 2× dichtheid, widgets/pagina's/app-bibliotheek, animaties, scherm zichtbaar in hand.
- Structureel: cache + optimistisch (direct openen), Esc = stap terug, terugvegen, deep links uit meldingen, meldingencentrum, zoeken overal, beter typen, tekst/telefoongrootte, loopmodus.

## Status
- **2.14.0 (27-12-2026):** Klusjes-app (beloning vast in de rij, tabel jobs, `./gradlew jobCheck`), Blockgram-activiteit (tabel
  gram_activity, meldingen ook na offline, tik opent de post). Schema 15. CCTV met Iris + Complementary getest: geen fouten.
- **2.8.0 klaar (22-10-2026):** camera's per stuk Beweging/Altijd aan, opname 5×/s alleen als actief, `/phone perf`,
  particle-index parkour, pinautomaat 2 hoog met live saldo + tijd (Figtree-font), opslaghub met live top-9 display,
  Esc = stap terug, telefoon onthoudt laatste app (5 min), cache voor chats en ranglijsten. Schema 6, protocol 8.
- **2.9.0 klaar (22-10-2026):** Figtree-font (normaal + vet) op 2× resolutie met optie Klassiek, startscherm met
  2 pagina's en widgets (bank, parkour, spelers in de buurt), bedieningspaneel, meldingencentrum met deep links en
  Niet storen, chat 2.0 (betaalkaart, locatiekaart, typt…, gelezen), zoeken vanaf het startscherm. Schema 7, protocol 9.
- **2.9.1 klaar (24-10-2026, was "3.0"):** scherm in je hand (vergrendelscherm met tijd, meldingen, navigatie),
  oplichten + arm-/camerahouding voor anderen, loopmodus (P ingedrukt houden), flits voor anderen, video opnemen
  (15 s) + delen in chats + MP4, duidelijke versiemelding vóór Fabric's registry-check, startscherm past op kleine
  schermen, CCTV draaien vloeiend, jar 8 MB kleiner. Schema 8, protocol 10.
- **2.12.5 (15-11-2026), Smart Home + zaklamp:** blok Slimme schakelaar (FACING + POWERED, zwak signaal 15 aan alle
  kanten, BER met naam + Aan/Uit, oranje stijl, textures uit tools/block-textures/smarthome.py), app Woning (kamers,
  schuifjes, Alles aan/uit, naam/kamer/delen), delen met vrienden uit de Kaart-app (tabel friends), tabel
  smart_switches (schema 13), zaklamp in het bedieningspaneel (lichtblokken op de plek waar je kijkt + bij je, alleen
  met de telefoon in de hand, opgeruimd bij uit/uitloggen/stoppen, na een crash via smartphone/flashlight-lights.txt).
  Protocol 18. Volgende: Blockgram (2.13.0).
- **2.12.4 (13-11-2026), fix videobellen lag:** beeld voor gesprekken en video-opnames wordt nu op de GPU verkleind
  (FrameGrabber: halverende stappen via TRACY_BLIT, alleen het kleine plaatje terugkopiëren, buffer hergebruikt, nooit
  twee tegelijk). Voorheen las vanilla's screenshotcode 8x per seconde het hele scherm terug en liep elke pixel langs
  op de render-thread. Protocol blijft 17 (alleen client).
- **2.12.3 (11-11-2026), geluid + gewoon bellen:** Simple Voice Chat-plugin (optioneel; verborgen eigen groep per
  gesprek, OPEN of ISOLATED via `callVoiceNearby`, daarna terug naar de oude groep), knoppen Bel/Video, spraakscherm
  met gezicht en geluidsstatus, Video alsnog aanzetten, terugbellen vanuit Recent, nieuw app-icoon (telefoonhoorn).
  Schema 12 (kolom calls.video), protocol 17. 
- **2.12.2 (11-11-2026), Bellen:** videobellen tussen spelers (app Bellen met Recent/Contacten), beltoon/wachttoon,
  opnemen met P als de telefoon weg is, live beeld (8 fps JPEG 144×192 via de server) met het gezicht van de ander
  (eigen skin, hoofd volgt de blik) voor zijn wereld, Draai/Camera uit, gesprek loopt door met de telefoon weg
  (groene balk, beeld op de telefoon in je hand), gespreksgeschiedenis (tabel calls). Schema 11, protocol 16.
- **2.12.1 (02-11-2026):** recepten verschijnen in het receptenboek (advancements die ze vrijgeven zodra je een
  ingrediënt hebt, bijv. ijzer voor de telefoon). Alleen data, protocol blijft 15.
- **2.12.0 (02-11-2026):** berichten verwijderen (voor mij / voor iedereen, tabel message_hidden, berichten-id's naar de
  client), notities afvinken in de telefoon (leesweergave met klikbare vinkjes), CCTV forceert eerste persoon en zet de
  camerastand terug. Schema 10, protocol 15.
- **2.11.1 (01-11-2026), fix wereldkaart:** Minecraft 26 nummert muisknoppen anders (links = 1, midden = 2,
  rechts = 3): daardoor werkten ☰, ⤢, ◎ en slepen niet. Nu: slepen met links of midden, rechtsklik = biome. Ook in
  het opslagscherm (links/rechts klikken stonden omgedraaid). Kaart veel lichter: icoontjes als textuur (~25× sneller),
  arcering met een paar lijnen, max. uitzoom 64 blokken/pixel en daarboven geen structures. Protocol blijft 14.
- **2.11.0 (28-10-2026), prikbord:** blok aan de muur, borden op dezelfde muur worden één bord (max 8×6, volle
  rechthoek), tekst + vinkjes + voortgangsbalk op het bord zelf, rechtsklik = groot scherm met vinkjes en bewerken,
  5 kleuren, "bewerkt door … geleden", eigenaar kan op slot zetten. Protocol 14. Mogelijke vervolgstappen: prikborden
  zoeken/bekijken in de telefoon, melding als een bord in je buurt verandert.
- **2.10.2 (28-10-2026), wereldkaart fase C:** groot scherm (⤢), X/Z + Ga, raster met labels, rechtsklik = biome
  markeren, admin: dimensiekiezer (1:8 omrekenen), shift+klik teleport (veilige plek, ook Nether), Controleren +
  Teleport op het structure-kaartje, `/phone worldmap pregen <straal> [dim] | stop`. Waypoint vanaf de kaart onthoudt
  de dimensie. Protocol 13, schema 9. Wereldkaart-plan 2.10 is hiermee af. Volgende idee: prikbord-blok.
- **2.10.1 (28-10-2026), wereldkaart fase B:** structures volgens Minecraft's eigen plaatsingsregels (mogelijk) en
  bevestigd/afgevallen zodra de chunk laadt (tabel worldmap_structures), 18 soorten incl. verlaten kamp (26.3),
  filterpaneel met aantallen + Alles/Niets, kaartje met Navigeren/Waypoint, zoeken vindt de dichtstbijzijnde, admin
  schakelt per soort zichtbaar voor spelers (paneel of `/phone worldmap types`). Protocol 12, schema 9.
  Volgende: fase C (groot scherm, dimensiekiezer, X/Z Ga, teleport, pregen).
- **2.10.0 (28-10-2026), wereldkaart fase A:** Hier/Wereld in de Kaart-app, biomekaart op 3 zoomniveaus met slepen en
  zoomen, straal 1024 + verkend gebied per speler, admin ziet alles, schijfcache, eigen thread (~60–110 ms per tegel,
  hoogte elke 8 px), `/phone worldmap info|clearcache|forget`. Notities: stijl Sticky/Strak en schaal 50–150%.
  Schema 9, protocol 11. Volgende: fase B (structures + filters), daarna C (groot scherm, admin-tools, pregen).
- **2.9.3 (28-10-2026):** Notities-app met sticky notes die je op je scherm kunt pinnen, verplaatsen en schalen (alleen lokaal). Volgende: wereldkaart 2.10 (plan van 26-10).
- **2.9.2 (24-10-2026):** jezelf zien bij live CCTV meekijken.
- Nog open voor 2.8.x: oorzaak lag uit de spark-meting van Rafi.

## Fasering
- 2.8: spark-fix, zuinigere camera's, /phone perf, nieuwe blokken, Esc/onthouden, caching.
- 2.9: nieuwe look (font, widgets, bedieningspaneel, meldingencentrum, chat 2.0, zoeken).
- 2.9.1 (eerst "3.0"): telefoon in de wereld (scherm in hand, loopmodus, foto-pose/flits, video delen).

## Ideeën voor later
- ~~Prikbord~~ gedaan in 2.11.0.

## Besloten (22-10-2026)
- Rafi installeert spark en stuurt de link van een parkour-meting; daarmee start 2.8.
- Pinautomaat 2 blokken hoog (onder/boven).
- Kleuren: blauw (bank), turquoise (opslag).
- Standaard het nieuwe scherpe font, "Klassiek" als optie.
- Textures niet pixelig maar strak/glad in telefoonstijl: 128 px per zijde (concept 2), Figtree-font op schermen.
- Volgorde 2.8 → 2.9 → 3.0.

Concept-2 generators staan in concept-blocks/ (tex2.py, models.py).
