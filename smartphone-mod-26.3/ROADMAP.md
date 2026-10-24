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
- **2.9.2 (24-10-2026):** jezelf zien bij live CCTV meekijken.
- Nog open voor 2.8.x: oorzaak lag uit de spark-meting van Rafi.

## Fasering
- 2.8: spark-fix, zuinigere camera's, /phone perf, nieuwe blokken, Esc/onthouden, caching.
- 2.9: nieuwe look (font, widgets, bedieningspaneel, meldingencentrum, chat 2.0, zoeken).
- 2.9.1 (eerst "3.0"): telefoon in de wereld (scherm in hand, loopmodus, foto-pose/flits, video delen).

## Besloten (22-10-2026)
- Rafi installeert spark en stuurt de link van een parkour-meting; daarmee start 2.8.
- Pinautomaat 2 blokken hoog (onder/boven).
- Kleuren: blauw (bank), turquoise (opslag).
- Standaard het nieuwe scherpe font, "Klassiek" als optie.
- Textures niet pixelig maar strak/glad in telefoonstijl: 128 px per zijde (concept 2), Figtree-font op schermen.
- Volgorde 2.8 → 2.9 → 3.0.

Concept-2 generators staan in concept-blocks/ (tex2.py, models.py).
