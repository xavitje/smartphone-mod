# Smartphone Plus (Fabric en NeoForge, Minecraft 26.4) – versie 2.15.0

Een moderne in-game smartphone met veel apps en een pinautomaat die diamanten omzet in
digitaal saldo. De server is altijd de enige autoriteit: de client toont gegevens en stuurt
verzoeken, maar bepaalt nooit uitkomsten.

## Installeren

1. Installeer **NeoForge** 26.4, of Fabric Loader 0.19.5 of nieuwer met **Fabric API** (voor 26.4) in `mods/`.
2. Zet `smartphone-neoforge-2.15.0.jar` of `smartphone-fabric-2.15.0.jar` in `mods/`, zowel op de server als bij elke speler.
   SQLite zit al in de jar, dus verder hoeft er niets geïnstalleerd te worden.
   **Server en spelers moeten precies dezelfde versie hebben.** Heeft een speler een andere versie,
   dan weigert de server hem bij het inloggen. Hij krijgt dan een melding welke versie hij nodig heeft
   (eerder gaf dit een crash bij het openen van Berichten of de pinautomaat).
3. Een bestaande wereld van versie 2.0.0 wordt bij de eerste start automatisch bijgewerkt.
   Saldo's, afschriften en berichten blijven behouden, en de oude zichtbaarheid wordt de nieuwe privacymodus.

**Recepten**
- Smartphone: `IGI / IRI / ICI` (I = ijzerstaaf, G = glaspaneel, R = redstone, C = koperstaaf).
- Alle recepten staan in het receptenboek zodra je een van de ingrediënten hebt (sinds 2.12.1).
- Pinautomaat: ijzerblokken, glaspanelen, een diamant en een redstoneblok. Hij is 2 blokken hoog, dus boven de plek moet ruimte zijn.
- Opslaghub: `IGI / CEC / IRI` (I = ijzerstaaf, G = glaspaneel, C = kist, E = enderparel, R = redstone).
- Slimme schakelaar: `ICI / RGR / III` (I = ijzerstaaf, C = koperstaaf, R = redstone, G = glaspaneel) → 2 stuks.
- Koppeltool: een stok, een koperstaaf en een amethistscherf schuin onder elkaar (zoals een zwaard).
- Telefoonhoesje: combineer de telefoon met een of meer kleurstoffen in het craftingvenster.
  De kleur zie je op het 3D-model in je hand en als rand om het scherm.

## Apps

| App | Wat het doet |
|---|---|
| **Berichten** | Privéberichten en **groepschats** aan online en offline spelers. Je kunt een groep maken, leden toevoegen, de groep verlaten en foto's delen. Elk gesprek heeft ongelezen-badges. |
| **Bank** | Saldo en afschriften met omschrijving. Er zijn drie tabbladen. **Saldo** is voor overmaken, met een live kostenindicatie. **Tikkie** is voor echte betaalverzoeken: de ander betaalt of weigert met één tik. **Vast** is voor vaste overboekingen per X Minecraft-dagen. |
| **Kaart** | Een minimap in blokkleuren met spelers als stip, waarbij vrienden een groene ster krijgen. **Waypoints** kun je opslaan op je huidige positie. Met **Navigeer** verschijnt een kompas met afstand bovenin je scherm, ook als de telefoon dicht is. |
| **Marktplaats** | Je biedt items aan uit je inventaris. De server houdt het item in bewaring (escrow). Een koper betaalt via de bank en krijgt het item direct, of bij de volgende login als hij offline was. Je kunt items ook weer terugnemen. |
| **Camera** | De telefoon gaat dwars voor je beeld als zoeker en **je kunt gewoon blijven lopen en rondkijken**, bijvoorbeeld om iets te volgen dat beweegt. Linksklik maakt de foto, met het scrollwiel zoom je in (tot 8×), en rechtsklik, Esc of P brengt je terug naar de telefoon. De foto bevat precies wat in de zoeker staat. Hij komt in **Foto's** en kun je in een chat of groep delen. |
| **Bellen** | Gewoon bellen of videobellen met andere spelers, waar ze ook zijn (ook in een andere dimensie). Met Simple Voice Chat hoor je elkaar. Bij video zie je hun gezicht (hun eigen skin, hun hoofd beweegt mee) voor hun echte wereld, of met *Draai* alleen wat zij zien. Recente gesprekken en gemiste oproepen staan in de app. |
| **112** | Tik twee keer op SOS. Je locatie gaat naar alle online spelers of alleen naar admins (instelbaar). Ontvangers horen een alarm en zien een pulserende SOS-stip op de kaart. |
| **Instellingen** | Achtergrond (5 stuks), beltoon, trillen, pop-ups, berichtvoorbeeld, 24-uursklok, privacy (Niemand / Vrienden / Iedereen) en het vriendenbeheer, allemaal op één plek. Daaronder staan de tarieven van de server. |
| **Opslag** | Lijst van je opslaghubs, plus die van spelers die jou als vriend hebben toegevoegd. Tik op een hub om hem **van overal** te openen, met hetzelfde scherm als bij de hub zelf. Esc brengt je terug naar de telefoon. Kan uit, of geld kosten per keer openen. |
| **Parkour** | Alle parcours met jouw beste tijd en het record. Tik op een parcours voor de ranglijst en om een speler uit te dagen; een uitdaging accepteer of weiger je ook hier. |
| **Blockgram** | Foto-app zoals Instagram, met een tabbalk onderin. **Home**: posts van iedereen (nieuwste eerst); van spelers die je nog niet volgt staat er *Voorgesteld voor jou* met een knop Volgen, plus een rij spelers om te volgen. **Zoeken**: spelers op naam en posts op bijschrift; leeg = een raster met nieuwe posts. **+**: foto uit je galerij met bijschrift plaatsen. **Profiel**: je gezicht, posts/volgers/volgend, een bio (*Profiel bewerken*) en een raster met je posts. Tik op een naam voor iemands profiel. Liken met het hartje of dubbeltikken op de foto, reageren onder een post. Meldingen bij een like, reactie of nieuwe volger, ook als je offline was; het hartje op Home toont ze allemaal. Eigen posts en reacties verwijderen; admins (`smartphone.blockgram.admin` of op) alles. Een foto die je uit je galerij wist, verdwijnt ook van Blockgram. Max. 60 posts per speler. |
| **Klusjes** | Laat een andere speler iets voor je doen tegen betaling, of verdien zelf. Plaats een klusje met uitleg, beloning en eventueel je plek. De beloning gaat meteen van je saldo en staat vast tot het klaar is. Wie het aanneemt meldt zich klaar; jij betaalt of stuurt het terug. Geen antwoord binnen `jobAnswerDays` (3) echte dagen = vanzelf betaald. Annuleren kan zolang niemand het doet, of als er zo lang niets gebeurt. Max. `maxJobsPerPlayer` (5) per speler, 3 tegelijk doen. Admins (`smartphone.jobs.admin` of op) kunnen elk lopend klusje betalen of annuleren. |
| **Woning** | Je Slimme schakelaars per kamer: overal vandaan aan of uit, een hele kamer tegelijk, naam en kamer kiezen, en de schakelaars van vrienden die ze met je delen. |
| **CCTV** | Alleen zichtbaar met de rechten `smartphone.cctv.view` (kijken) of `smartphone.cctv.manage` (ook draaien en hernoemen), of als op. Lijst van alle beveiligingscamera's; tik om live mee te kijken. |
| **Rekenmachine**, **Klok** | Een rekenmachine en een klok die echte tijd én wereldtijd toont. Daarnaast een stopwatch met rondetijden en een timer die afgaat als de telefoon dicht is. |

**Bediening**
- Open de telefoon met rechtsklik terwijl je hem vasthoudt, of met de **sneltoets P** (instelbaar
  bij Besturing). Voor de sneltoets moet de telefoon wel ergens in je inventaris zitten.
- **Esc gaat één stap terug**: eerst uit een tekstveld, dan uit een formulier, dan naar de vorige app en pas op het
  startscherm gaat de telefoon weg. Direct wegleggen gaat met P, E (inventaris) of door naast de telefoon te klikken.
- Leg je de telefoon weg en pak je hem binnen 5 minuten weer, dan staat hij nog in dezelfde app.
  Gesprekken en ranglijsten die je eerder opende staan er meteen; nieuwe gegevens komen er stil bij.
- Bij een naamveld (Bank, of zoeken in Berichten) zie je een zoeklijst met spelers.
  Online spelers staan bovenaan met een groene stip. Tab vult de eerste naam in.
- De rekenmachine werkt ook met het toetsenbord: cijfers, `+ - * /`, Enter, Backspace en C.
- Instellingen: **thema** Donker, Licht of Auto (licht overdag en donker 's nachts in de wereld) en
  zes **beltonen** (je hoort ze bij het kiezen).
- Foto's van de Camera worden ook op je eigen computer bewaard, in `.minecraft/screenshots/smartphone/`.
- De pinautomaat heeft animaties: het geld vliegt erin, het saldo telt op, er komt geld uit de uitgifte
  en je hoort piepjes, munten en een biljettenteller.

Meldingen verschijnen als banner in de telefoon, of als kaartje rechtsboven in je scherm
wanneer de telefoon dicht is. Ze hebben een eigen geluid of trilling. De rest van de afwerking:
- apps schuiven open en dicht;
- de telefoon schuift omhoog bij het openen;
- er is een statusbalk met echte tijd en een dynamic island;
- je gaat terug naar het startscherm met de home-indicator.

## Wereldkaart (2.10.0, fase A: biomes)

- De Kaart-app heeft bovenin **Hier | Wereld**. *Hier* is de bekende minimap; *Wereld* is een uitgezoomde kaart in
  biomekleuren, zoals Chunkbase. Slepen = verschuiven, scrollen = zoomen (drie niveaus: 4, 16 en 64 blokken per
  pixel, vloeiend daartussen), ◎ = terug naar jezelf. Onder de kaart staan de coördinaten en de biome onder je muis,
  en er is een schaalbalk. Spelers, vrienden en waypoints staan erop zoals op de minimap.
- **Wie ziet wat:** spelers zien een cirkel van `worldMapRadius` blokken (standaard 1024) rond waar ze nu staan,
  in de dimensie waar ze zijn. Wat ze ooit binnen die cirkel hadden blijft zichtbaar (verkend gebied, per speler en
  per dimensie). De rest is gearceerd. Admins (`smartphone.worldmap.admin` via LuckPerms, anders op-niveau 2) zien
  de hele wereld. De server knipt de randen zelf af; buiten je bereik komt er geen data binnen.
- **Hoe het werkt:** de server rekent de biomes uit met Minecraft's eigen generator (dus ook met worldgen-mods),
  zonder chunks te laden, op een eigen achtergrondthread. Een tegel (64×64 pixels) kost ongeveer 60–110 ms en wordt
  daarna bewaard in `<wereld>/smartphone/worldmap/` (max. `worldMapCacheMaxMB`). De seed gaat nooit naar de client.
- **Commando's:** `/phone worldmap info` (tegels, gemiddelde tijd, wachtrij, cache), `/phone worldmap clearcache
  [dimensie]`, `/phone worldmap forget <speler>`. `/phone perf` toont ook een regel wereldkaart.

## Structures op de wereldkaart (2.10.1, fase B)

- Op de Wereld-kaart staan structures als rondjes met een letter in hun eigen kleur: dorpen (V), buitenposten (P),
  landhuizen (M), tempels (D/J), heksenhutten (H), iglo's (I), oceaanmonumenten (O), ruïnes (R), scheepswrakken (S),
  verwoeste portalen (◇), strongholds (E), oude steden (A), proefkamers (T), verlaten kampen (K), netherforten (F),
  bastions (B) en endsteden (C). Uitgezoomd worden het kleine stipjes, zodat de kaart leesbaar blijft.
- **Mogelijk / bevestigd:** de server voorspelt structures met de regels van Minecraft zelf (seed, afstand, biome).
  Een voorspelling is *mogelijk* (lichter rondje). Zodra iemand in de buurt is geweest en de chunk geladen is, kijkt
  de server wat er echt staat: dan wordt hij *bevestigd* (groen stipje) of verdwijnt hij van de kaart.
  Endsteden staan er standaard pas op als ze bevestigd zijn (`worldMapShowUnconfirmedEndCities`).
- **Filter (☰ linksboven):** per soort een vinkje en hoeveel er in beeld zijn, met *Alles* en *Niets*. Wat je
  verbergt onthoudt je eigen pc.
- **Tik op een rondje** voor naam, X/Z, afstand en status, met **Navigeren** (pijl in de HUD) en **Waypoint**
  (opslaan in je waypoints).
- **Zoeken** op het startscherm vindt ook structures: typ bijvoorbeeld "dorp" of "stronghold" en je krijgt de
  dichtstbijzijnde, met Navigeren.
- **Wie ziet wat:** spelers zien structures binnen `worldMapStructureRadius` (standaard 768) en in hun verkende
  gebied. Admins zien alles en hebben in het filter per soort een schakelaar *zichtbaar voor spelers* (bewaard in
  `worldMapPlayerStructures`; ook via `/phone worldmap types [<soort|*> on|off]`). Mijnschachten, begraven schatten
  en netherfossielen staan er bewust niet op.

## Prikbord (2.11.0)

- Nieuw blok **Prikbord** (gebruiksvoorwerpen-tab; recept: 7 stokken + papier + plank → 2 stuks). Hang het aan een
  muur, net als een schilderij. Prikborden naast en boven elkaar op dezelfde muur worden **één groot bord** (tot 8
  breed en 6 hoog, zolang het een volle rechthoek is). De tekst schaalt mee met het formaat.
- **Iedereen** ziet wat erop staat. Rechtsklik opent het bord groot op je scherm: klik een vinkje aan of uit, of
  tik op **Bewerken**. Zelfde schrijfwijze als de Notities-app: eerste regel = titel, `[ ]` = vinkje, `[x]` = klaar.
  Met vinkjes staat er onderaan een voortgangsbalk (bijv. 3/4). Vijf papierkleuren.
- Onder het bord staat wie het als laatste bewerkt heeft en wanneer. De eigenaar (wie het plaatste) kan het **op
  slot** zetten: dan kan alleen hij (en admins, `smartphone.board.admin` of op) het nog aanpassen.
- Bord groter maken of een blok weghalen: wat erop stond gaat mee naar het nieuwe bord; er gaat geen tekst verloren.
  Een telefoon is niet nodig.

## Grote wereldkaart en admin-tools (2.10.2, fase C)

- **Groot scherm:** de knop ⤢ rechtsboven op de Wereld-kaart opent de kaart over je hele scherm (Esc of dezelfde knop
  = terug naar de telefoon). Bovenin: X/Z invullen + **Ga** (of Enter) om erheen te kijken, en **Raster** voor lijnen
  met coördinaten (X = 0 en Z = 0 feller). Onderin coördinaten en biome onder je muis.
- **Muis:** linkermuisknop of middelste muisknop ingedrukt = kaart verschuiven, scrollen = zoomen (tot 64 blokken
  per pixel; helemaal uitgezoomd verdwijnen de structure-icoontjes zodat het vlot blijft).
- **Biome markeren:** rechtsklik op de kaart (ook op de telefoon) en alles behalve die biome wordt donker, zodat je
  bijvoorbeeld alle paddenstoeleilanden of kersenbossen ziet. Nog eens rechtsklikken of × op het label = uit.
- **Alleen admins:**
  - kiezen tussen **Overworld / Nether / End**, ook als ze er zelf niet zijn (de kaart rekent 1 : 8 om tussen
    Overworld en Nether; ◎ springt terug naar je eigen dimensie);
  - **Shift+klik** = teleporteren naar die plek (de server laadt de chunk en zoekt vaste grond, in de Nether onder
    het dak);
  - op het kaartje van een structure: **Controleren** (de server genereert die chunk net ver genoeg om te weten of
    de structure er echt staat; daarna bevestigd of weg) en **Teleport**;
  - `/phone worldmap pregen <straal> [dimensie]` rekent alle kaarttegels binnen die straal alvast uit (rond waar je
    staat, of 0,0 vanaf de console), grof eerst en van binnen naar buiten, alleen als spelers niet zelf zitten te
    wachten. Voortgang in de chat; `/phone worldmap pregen` = status, `pregen stop` = stoppen.

## Slimme schakelaar en zaklamp (2.12.5)

- Nieuw blok **Slimme schakelaar** (recept: ijzer, koper, redstone en een glazen paneel → 2 stuks). Zolang hij aan
  staat geeft hij aan alle kanten een redstone-signaal, net als een hendel: lampen, deuren, pistons en redstone ernaast
  reageren. Op zijn scherm staan een grote schakelaar, zijn naam en of hij aan of uit staat (live).
- De app **Woning** (oranje huisje) toont al je schakelaars per kamer. Tik op het schuifje om hem aan of uit te zetten,
  waar je ook bent (ook in een andere dimensie: de chunk wordt even geladen). *Alles aan* / *Alles uit* per kamer.
  Tik op een schakelaar om hem een naam en kamer te geven.
- **Delen:** staat *Vrienden mogen schakelen* aan (standaard), dan kunnen je vrienden uit de Kaart-app hem ook
  bedienen, in hun eigen Woning-app onder *Gedeeld door vrienden* en met rechtsklik op het blok. Anderen niet;
  operators wel.
- **Zaklamp** in het bedieningspaneel (tik op de batterij): zolang de telefoon in je hand is, schijnt er echt licht
  waar je naar kijkt (tot 28 blokken ver) en een beetje om je heen. Andere spelers zien het licht ook. Het werkt met
  onzichtbare lichtblokken in de lucht die meebewegen; na het uitzetten, uitloggen of een crash worden ze opgeruimd.

## Bellen en videobellen (2.12.2, geluid en gewoon bellen in 2.12.3)

- **Geluid via Simple Voice Chat:** staat [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) op de server
  en bij beide spelers, dan horen jullie elkaar zodra het gesprek begint, waar je ook bent. Het gesprek zet jullie
  even in een eigen, verborgen spraakgroep; na het ophangen ga je terug naar je oude groep. Met `callVoiceNearby`
  (standaard aan) horen spelers naast je je ook nog praten, net als in het echt. Zonder Simple Voice Chat werkt
  bellen ook, maar dan zonder geluid (de app laat dat zien).
- **Gewoon bellen** (*Bel*) of **videobellen** (*Video*). Bij gewoon bellen zie je het gezicht van de ander, de tijd en
  of er geluid is; met de knop *Video* zet je je camera alsnog aan. Tik in Recent op een gesprek om op dezelfde manier
  terug te bellen.
- Open **Bellen**, kies *Contacten* en tik op *Bel* of *Video* bij een online speler. De ander hoort een beltoon en ziet
  "… belt je – druk op P om op te nemen" (ook met de telefoon weg); in de telefoon tikt hij op *Opnemen* of *Weigeren*.
- Tijdens het gesprek vult de ander het scherm: **zijn gezicht** (zijn skin, het hoofd volgt waar hij kijkt) voor
  **zijn echte wereld**, live. Jij staat klein rechtsboven. Knoppen: *Camera* (aan/uit), *Draai* (je wereld laten zien
  zonder je gezicht; ook door op jezelf te tikken) en *Ophangen*.
- Leg je de telefoon weg, dan loopt het gesprek door: een groene balk links laat de tijd zien, en de telefoon in je
  hand toont de ander. In de telefoon brengt het groene pilletje linksboven je terug naar het gesprek.
- Hoe het werkt: een paar keer per seconde (standaard 8) gaat een klein JPEG-beeld (144×192, ongeveer 5 kB) van
  wat je ziet, plus waar je kijkt, via de server naar de ander. Alleen de wereld, nooit je scherm of chat. Niets
  wordt bewaard behalve een regel in de gespreksgeschiedenis. Het geluid gaat via Simple Voice Chat (zie boven).
- Bezet, offline, geen telefoon bij je, geen antwoord (na 30 s): de beller krijgt een melding, de ander een
  gemiste oproep. Met *Niet storen* aan trilt de telefoon in plaats van te bellen.

## Berichten verwijderen en notities afvinken (2.12.0)

- **Berichten verwijderen:** klik op een bericht (of rechtsklik op een foto, locatie of betaalverzoek) voor opties.
  *Verwijder voor mij* haalt het alleen uit jouw gesprek. *Voor iedereen* (alleen je eigen berichten, niet bij
  betaalverzoeken) vervangt het bij iedereen door "Dit bericht is verwijderd".
- **Notities afvinken in de telefoon:** een notitie opent nu eerst als leesweergave; tik op een vinkje (of de regel)
  om het af te vinken, tik ergens anders of op *Bewerken* om te schrijven. Nieuwe en lege notities openen meteen
  om te schrijven. (Vastgepinde notities op je scherm vink je af via *Notities op scherm schikken*.)
- **CCTV in derde persoon:** meekijken met een camera is nu altijd in eerste persoon (ook als je F5 had aanstaan);
  daarna krijg je je eigen camerastand terug.

## Notities (2.9.3)

- Nieuwe app **Notities** (startscherm, pagina 2). Je notities staan als sticky notes in een raster; tik er een aan om
  te schrijven. De eerste regel is de titel, een regel die begint met `[ ]` wordt een vinkje (`[x]` = afgevinkt).
  Kies een van vijf kleuren.
- **Op scherm pinnen:** een vastgepinde notitie zie je tijdens het spelen als sticky note op je scherm (licht
  gekanteld, met een stukje plakband). Nieuwe pins zoeken zelf een vrije plek langs de rechterkant.
- **Schikken:** in de Notities-app → *Notities op scherm schikken*: sleep om te verplaatsen, sleep de hoek (of
  scroll) voor de grootte (de tekst schaalt mee), × om los te maken en klik op een vinkje om het af te vinken.
  Esc of *Klaar* gaat terug naar de telefoon.
- **Uiterlijk (2.10.0):** onder in de Notities-app kies je *Sticky notes* of *Strak en klein* (donkere, compacte
  kaartjes die alleen zo hoog zijn als de tekst), en met − / + de grootte van alle notities op je scherm (50–150%).
- Notities staan alleen op je eigen pc (`config/smartphone-notes.json`); de server ziet ze nooit. Zoeken op het
  startscherm vindt ook je notities. Ze zijn verborgen met F1, in de camera en bij CCTV.
- Alleen de client verandert: een 2.9.3-client werkt met een 2.9.1/2.9.2-server.

## 2.9.2

- CCTV live meekijken: je ziet nu ook jezelf als je voor de camera staat (bij terugkijken kon dat al).

## De telefoon in de wereld (2.9.1)

- **Scherm in je hand:** je ziet de voorkant van je telefoon, met een vergrendelscherm: tijd, datum, je laatste
  meldingen en de navigatie (naam en afstand). Andere spelers zien je scherm oplichten als je de telefoon gebruikt.
- **Houding:** gebruik je de telefoon, dan komt je arm omhoog en kijk je naar het scherm; met de camera houd je hem met
  twee handen voor je. Alleen als je de telefoon echt in je hand hebt.
- **Loopmodus:** houd **P** ingedrukt in de telefoon (of tik op *Lopen* in het bedieningspaneel). De telefoon wordt klein
  rechtsonder en blijft live (kaart, chat, navigatie) terwijl je loopt, bouwt of parkourt. Tik op P = weer groot,
  P ingedrukt houden = wegleggen.
- **Flits:** een foto met flits laat voor spelers in de buurt een flits en sluitergeluid zien/horen. Kijk je naar de
  fotograaf, dan word je even verblind. Flits aan/uit met **↑** in de camera.
- **Video:** in de camera wissel je met **←/→** tussen foto en video. Klik = opname starten/stoppen (max. 15 seconden,
  10 beelden per seconde, 256×128). De video komt in Foto's (bovenaan, onder *Video's*), wordt als .mp4 opgeslagen in
  `.minecraft/screenshots/smartphone/` en kan in een chat worden gedeeld (+ → Video). Elke video kun je afspelen,
  pauzeren en als MP4 opslaan. De server bewaart per speler de nieuwste `maxVideosPerPlayer` (standaard 10).
- **Duidelijke versiemelding:** spelers met een andere versie van de mod krijgen nu direct te zien welke versie de
  server heeft, in plaats van Fabric's melding over "onbekende registry entries".
- **Fixes:** het startscherm past nu ook op kleine schermen / hoge GUI-schaal (dock viel over de apps); CCTV-camera
  draaien met de muis volgt nu vloeiend (de server trok het beeld steeds terug); de jar is 8 MB kleiner (alleen de
  SQLite-bibliotheken voor Windows, macOS en Linux).

## Nieuwe look van de telefoon (2.9.0)

- **Scherp lettertype:** de telefoon gebruikt nu Figtree (TTF, SIL OFL) op 2× resolutie, met een echte vette variant
  voor titels. Wil je het oude Minecraft-font terug: Instellingen → Lettertype → Klassiek.
- **Startscherm met widgets en 2 pagina's:** klok en datum, je saldo (plus openstaande verzoeken), je beste
  parkourtijd en spelers in de buurt met afstand en richting. Blader met het scrollwiel, ←/→ of de stipjes.
- **Bedieningspaneel:** tik rechtsboven op de statusbalk. Navigatie, thema, beltoon, Niet storen, camera,
  zichtbaarheid, betalen, SOS en schuifjes voor muziek- en hoofdvolume.
- **Meldingencentrum:** tik linksboven op de statusbalk. De laatste 40 meldingen; tik erop om meteen naar het
  juiste gesprek of de juiste app te gaan (dat werkt ook bij de pop-up). Niet storen zet geluid en pop-ups uit.
- **Chat 2.0:** betaalverzoeken verschijnen als kaart in het gesprek (Betalen/Weigeren met één tik), deel je
  locatie als kaart (tik = navigeren), zie wanneer de ander typt en of je bericht gelezen is. Via **+** stuur je
  een foto, je locatie of een betaalverzoek.
- **Zoeken:** de zoekbalk op het startscherm, of begin gewoon te typen op het startscherm. Vindt apps, spelers,
  waypoints en parcoursen; Enter opent het eerste resultaat.

## Nieuw uiterlijk van pinautomaat en opslaghub (2.8.0)

- **Pinautomaat**: een kiosk van 2 blokken hoog met een verlicht scherm in de stijl van de Bank-app. Sta je ervoor,
  dan toont het scherm **jouw eigen saldo** (alleen op jouw scherm) en de echte tijd; anderen zien "Welkom".
  Pinautomaten van vóór 2.8 waren 1 blok: ze krijgen hun bovenkant zodra iemand ze gebruikt (als daar ruimte is).
- **Opslaghub**: het display laat live de 9 items zien waar je het meest van hebt, met aantallen, het aantal gekoppelde
  kisten en een vulbalk. Het werkt bij zodra er iemand binnen 24 blokken is (elke 5 seconden, of meteen na in- of
  uitnemen). Het lichtpad bovenop knippert als iemand de hub via de telefoon opent.
- Schermen en lichtstrips geven licht. De teksten gebruiken het lettertype Figtree (SIL Open Font License,
  zie `assets/smartphone/font/figtree-ofl.txt`).

## Opslagnetwerk (nieuw in 2.4.0)

Eén blok waarmee je bij alle gekoppelde kisten tegelijk kunt, zodat je niet meer langs je sorter hoeft te lopen.
De items blijven gewoon in je kisten liggen: de hub kijkt erin en pakt eruit.

**Koppelen met de Koppeltool**
1. Rechtsklik op de **Opslaghub**: de tool onthoudt die hub (je ziet hem glimmen en de tooltip toont welke).
2. Rechtsklik op een kist, vat of shulkerdoos: gekoppeld. Nog een keer klikken ontkoppelt hem. Bij een
   dubbele kist gaan beide helften altijd samen.
3. Voor een hele gang tegelijk: **shift + rechtsklik op twee hoeken**. Alles daartussen wordt gekoppeld.
   Hoppers worden overgeslagen, zodat je sorter er niet in komt. Chunks die niet geladen zijn worden
   overgeslagen; loop daarheen en doe het nog eens.
4. Houd je de tool vast, dan zie je groene sterretjes op gekoppelde kisten in de buurt en een lichtstraal op de hub.
   Shift + rechtsklik in de lucht maakt de tool leeg.

Een afgebroken kist wordt vanzelf ontkoppeld. Standaard kan één hub 4096 kisten koppelen binnen 256 blokken.

**Het scherm**
- Alle items van alle kisten bij elkaar, met het totaal per soort. Zoeken op naam (of `@mod`), sorteren op
  aantal, naam of ID.
- Lege hand: linksklik pakt een stack, rechtsklik een halve stack, en shift-klik zet hem direct in je inventaris.
- Iets vast aan je muis: linksklik slaat alles op, rechtsklik slaat er één op. Shift-klik in je inventaris
  slaat die stack op.
- De knop ⇩ slaat je hele inventaris op, behalve je hotbar.
- Opslaan vult eerst bestaande stapels aan, dan lege vakken in kisten waar dat item al ligt, en pas daarna
  een willekeurig leeg vak. Zo blijft een gesorteerde opslag netjes.
- Het balkje onder het raster laat zien hoe vol het netwerk is.

**Wie mag erbij?**
- Bij het blok zelf kan iedereen erbij, net als bij een kist. Met `storageHubPrivate: true` mogen alleen de eigenaar,
  diens vrienden en admins erbij.
- Via de telefoon kunnen alleen de eigenaar en spelers die de eigenaar als vriend heeft toegevoegd erbij
  (Instellingen → vrienden).
- Kisten in niet-geladen chunks worden geladen zolang het scherm open is, zonder dat ze tikken. Tot ze geladen
  zijn, staat er "x laden…" bij.

## Parkour (nieuw in 2.5.0)

Volledig server-side en met gewone blokken: er komen geen nieuwe blokken of items bij.

**Parcours maken (admin)**
```
/parkour create <naam>            nieuw parcours
/parkour setstart <naam>          ga op de start staan (drukplaat of blok onder je voeten)
/parkour addcheckpoint <naam>     op elk checkpoint, in volgorde
/parkour setfinish <naam>         op de finish
/parkour hologram <naam> [remove] zwevende top 10 op jouw plek
/parkour setreset <naam> <y|here|auto>   onder deze hoogte word je teruggezet (auto = 3 onder het laagste blok)
/parkour water <naam> on|off      water zet je terug (lava altijd)
/parkour removecheckpoint <naam> [nr] · info <naam> · resettimes <naam> [speler] · delete <naam>
/parkour reward <naam>                    beloning bekijken
/parkour reward <naam> additem            voegt het item/de stapel in je hand toe (mag vaker)
/parkour reward <naam> money <bedrag>     saldo op de bank
/parkour reward <naam> clear | resetclaims [speler]
/parkour protect <naam> auto [marge]      beschermt het gebied rond alle parcoursblokken (standaard 4 blokken marge)
/parkour protect <naam> pos1 | pos2 | off zelf twee hoeken kiezen, of uitzetten
```
**Beloning:** spelers krijgen die alleen bij hun eerste keer halen (niet bij een oefenrun met effecten).
Ze zien bij de start wat ze kunnen verdienen. Items komen in de inventaris (vol = op de grond), geld op de bank.

**Bescherming:** start-, checkpoint- en finishblokken kun je nooit breken. Met `protect` kan in het hele gebied
niemand breken, blokken plaatsen of emmers legen, behalve admins in creative. Explosies (creepers, TNT)
worden niet tegengehouden: zet daarvoor eventueel `mobGriefing` uit of houd mobs weg bij het parcours.
Staat je op een drukplaat of tapijt, dan is dat het blok; anders het blok onder je voeten.

**Spelen**
- Loop op de start; de timer begint zodra je eraf stapt. De tijd staat in je actiebalk, met checkpoints en je record.
- Checkpoints moeten in volgorde. Bij elk checkpoint zie je of je voor of achter ligt op je record.
- Vallen onder de resethoogte, water of lava: terug naar je laatste checkpoint (tijd loopt door).
  **Twee keer snel sneaken** doet hetzelfde. Geen valschade tijdens een run.
- Vliegen, elytra, creative, teleporteren (/tp, enderparel, chorus fruit) of doodgaan stopt de run.
  Sinds 2.7.1 kijkt de mod naar echte teleports in plaats van naar hoe ver je in één tick bewoog; snel vallen
  bij lag stopte de run daardoor soms ten onrechte.
- Met speed, jump boost, levitation of slow falling telt de run niet voor de ranglijst.
- Nieuw serverrecord: iedereen krijgt een bericht.

**Racen**
- `/parkour race <naam> <speler>` of via de Parkour-app: de ander krijgt een melding met [Accepteren]/[Weigeren].
- `/parkour race <naam>` zonder speler: iedereen die binnen 8 blokken van de start staat doet mee.
- Iedereen moet binnen 32 blokken van de start staan (`parkourRaceRadius`). Jullie worden op de start gezet,
  staan stil tijdens 3-2-1 en bij GO gaan jullie. In de actiebalk zie je hoe ver de koploper is. Wie het eerst
  finisht wint; gewonnen races staan in de ranglijst.

Overige commando's voor iedereen: `/parkour list`, `/parkour top <naam>`, `/parkour reset`, `/parkour leave` (of `/pk`).

## Beveiligingscamera's / CCTV (nieuw in 2.6.0)

**Camera:** craft met `III / IOG / .R.` (I = ijzerstaaf, O = observer, G = glaspaneel, R = redstone). Hang hem op
een muur, aan het plafond of zet hem op de grond. Met de manage-recht: rechtsklik draait hem 22,5°, shift +
rechtsklik kantelt hem. Een naam geef je met een aambeeld of in de app.

**Per camera: Beweging of Altijd aan (nieuw in 2.8.0)**, in de CCTV-app via ⚙ (alleen met manage-recht):
- **Beweging** (standaard voor nieuwe camera's): de camera slaapt tot er een speler binnen 2 chunks is
  (`cctvMotionRadius`, 32 blokken) of iemand meekijkt. Dan neemt hij op. Terugspoelen toont de laatste beweging.
  Zijn chunk wordt niet geladen gehouden; als je meekijkt laadt hij vanzelf.
- **Altijd aan**: houdt zijn chunk geladen (zoals /forceload) en neemt altijd de laatste 30 seconden op. Kost de server het meest.
- In de lijst zie je per camera "altijd aan", "beweging · neemt op" of "beweging · slaapt".
- Camera's die al bestonden voor 2.8 blijven "Altijd aan" (zoals ze waren), behalve als `cctvKeepLoaded` op false stond.

**Live kijken:** in de CCTV-app op een camera tikken. Je beeld springt naar de camera; je lichaam blijft staan.
Slepen met de muis draait de camera (alleen met manage), scrollen zoomt (tot 6×), ← / → wisselt van camera,
Esc gaat terug naar de telefoon. Krijg je schade, dan word je direct teruggezet. Het rode lampje op de camera
knippert zolang iemand meekijkt.

**Hoe het werkt:** de server slaat geen beelden op. Tijdens het kijken behandelt de server de camera als
jouw "ogen" voor het versturen van chunks en entities (mixins op `ChunkMap`), en jouw eigen Minecraft tekent het
echte beeld. Camera's in een andere dimensie dan waar je staat kun je niet bekijken.

### Terugspoelen en clips (nieuw in 2.7.0)

- **⏪ 30s terug (R):** tijdens live kijken spoel je terug naar wat de camera de laatste 30 seconden zag.
  Je krijgt een tijdlijn (klikken of slepen), pauze/afspelen (spatie), ½× / 1× / 2× en **● LIVE (L)** om terug te gaan.
  Esc in een opname gaat eerst terug naar live.
- **✂ Clip (C):** bewaart de laatste 30 seconden (of de opname die je bekijkt) op **je eigen computer** in
  `.minecraft/cctv/clips/`. In de app staan ze onder het tabblad **Clips**: ▶ speelt af (vanuit de camera),
  🗑 verwijdert. Een clip is klein (een paar kB), want het is geen video maar een opname van posities.
- **MP4:** zet de opname om naar een gewone video (20 fps, in je venstergrootte, bij grote schermen verkleind tot ongeveer 960 pixels breed) in `.minecraft/cctv/videos/`, om te delen
  buiten Minecraft. Dit duurt even lang als de opname zelf; het beeld wordt in die tijd vastgelegd.
- **Hoe het werkt:** de server onthoudt alleen in het geheugen, voor de laatste 30 seconden, waar spelers, mobs,
  items en voertuigen binnen `cctvRecordRadius` blokken stonden (5× per seconde), plus welke blokken veranderden.
  Bij terugspoelen krijgt jouw client die gegevens en speelt ze na met nep-entities in het echte camerabeeld.
  Op de schijf van de server komt niets. Na een herstart of het weghalen van de camera is het buffer leeg.

**Rechten:** `smartphone.cctv.view` en `smartphone.cctv.manage` via LuckPerms; zonder permissieplugin alleen ops.

## Admincommando's (permissieniveau 2)

```
/phone balance <speler>
/phone give|take|set <speler> <bedrag>
/phone log [speler] [aantal]       laatste overboekingen
/phone suspicious                  grote bedragen (24 uur) en spelers met veel overboekingen per uur
/phone export                      alle transacties naar <wereld>/smartphone/transactions-<datum>.csv
/phone backup                      maak nu een back-up van de database
/phone perf                        wat de mod per tick kost (laatste 30 s), per onderdeel, plus TPS en camera's
```
Spelernamen worden aangevuld met Tab.

## Back-ups

- **Automatisch:** de server maakt elke 24 uur (en bij het starten, als de laatste back-up ouder is)
  een kopie van de database in `<wereld>/smartphone/backups/`. De laatste 7 blijven bewaard.
  De server hoeft daarvoor niet uit.
- **Bij een update:** voordat de database wordt bijgewerkt naar een nieuwere versie, maakt de mod
  eerst een extra kopie (`before-upgrade-…`).
- **Terugzetten:** stop de server, vervang `smartphone/smartphone.db` door de back-up (en verwijder
  `smartphone.db-wal` en `smartphone.db-shm`), en start de server weer.
Elke admincorrectie komt ook in het logboek, als type `ADMIN` met de naam van de admin.

## Configuratie (`config/smartphone.json`, op de server)

| Sleutel | Standaard | Betekenis |
|---|---|---|
| `currency` | diamond = 1, diamond_block = 9 | Items die de pinautomaat accepteert, met hun waarde |
| `startingBalance` | 0 | Startsaldo voor nieuwe accounts |
| `maxTransfer` | 1 000 000 | Grootste enkele overboeking |
| `transferFeePercent` / `transferFeeMinimum` | 0 / 0 | Transactiekosten (gaan uit de economie) |
| `dailyInterestPercent` / `interestMaxBalance` | 0 / 1 000 | Rente per Minecraft-dag, over maximaal dit saldo |
| `marketFeePercent` | 0 | Percentage dat de Marktplaats inhoudt bij verkoop |
| `maxListingsPerPlayer` / `maxListingPrice` | 10 / 1 000 000 | Limieten voor de Marktplaats |
| `maxGroupMembers` / `maxWaypoints` / `maxPhotosPerPlayer` | 20 / 30 / 40 | Limieten per speler |
| `maxVideosPerPlayer` | 10 | Video's per speler op de server (oudste verdwijnt; 0 = video delen uit) |
| `worldMapEnabled` | true | Wereld-tab aan voor spelers (admins hebben hem altijd) |
| `worldMapRadius` | 1024 | Straal in blokken waarbinnen spelers biomes zien |
| `worldMapRememberExplored` | true | Verkend gebied blijft per speler zichtbaar |
| `worldMapDimensions` | overworld, the_nether, the_end | Dimensies waar spelers de kaart hebben |
| `worldMapThreads` | 1 | Achtergrondthreads voor het rekenwerk |
| `worldMapMaxQueuePerPlayer` | 64 | Maximaal openstaande tegelverzoeken per speler |
| `worldMapCacheMaxMB` | 512 | Grens voor de tegelcache op schijf (oudste eerst weg) |
| `worldMapStructureRadius` | 768 | Straal in blokken waarbinnen spelers structures zien |
| `worldMapPlayerStructures` | `["*"]` | Soorten structures die spelers zien (`*` = alle) |
| `worldMapShowUnconfirmedEndCities` | false | Endsteden al tonen voordat ze bevestigd zijn |
| `callsEnabled` | true | Videobellen aan of uit |
| `callMaxFps` | 8 | Beelden per seconde per kant van een gesprek (1–10) |
| `callRingSeconds` | 30 | Hoe lang een oproep overgaat voordat hij gemist is |
| `callVoiceNearby` | true | Met Simple Voice Chat: spelers naast je horen je nog tijdens een gesprek (false = alleen elkaar) |
| `emergencyTarget` | `all` | `all` of `admins`: wie een 112-melding krijgt |
| `emergencyCooldownSeconds` | 60 | Wachttijd tussen noodmeldingen |
| `suspiciousAmount` / `suspiciousTransfersPerHour` | 1 000 / 20 | Drempels voor `/phone suspicious` |
| `backupIntervalHours` / `backupsToKeep` | 24 / 7 | Automatische back-ups (0 = uit) |
| `maxMessageLength`, `messageCooldownMs`, `transferCooldownMs` | 256, 750, 1000 | Spambeveiliging |
| `gpsRadius` / `gpsIntervalTicks` / `gpsVisibleByDefault` | 256 / 10 / true | GPS-instellingen |
| `storageMaxLinks` / `storageMaxRange` / `storageMaxAreaSize` | 4096 / 256 / 128 | Opslagnetwerk: kisten per hub, afstand tot de hub, grootste gebied voor shift-koppelen |
| `storageRemoteAccess` / `storageRemoteFee` | true / 0 | Opslag openen via de telefoon, en wat dat per keer kost |
| `storageHubPrivate` | false | Ook bij het blok alleen eigenaar, vrienden en admins |
| `parkourRaceRadius` / `parkourMarkerParticles` | 32 / true | Afstand tot de start om mee te racen; deeltjes op start, checkpoints en finish |
| `cctvDefaultMode` | `motion` | Modus van nieuw geplaatste camera's: `motion` of `always` |
| `cctvMotionRadius` | 32 | Afstand (blokken, 16–64) waarop een bewegingscamera wakker wordt |
| `cctvViewDistance` | 4 | Zichtafstand (chunks) tijdens meekijken |
| `cctvKeepLoaded` | true | Alleen gebruikt bij de upgrade naar 2.8: bestaande camera's worden "Altijd aan" als dit true is |
| `cctvRecordRadius` | 24 | Straal (blokken, 4–64) rond een camera die 30 seconden in het geheugen wordt bijgehouden voor terugspoelen |

De persoonlijke instellingen (achtergrond, geluid enzovoort) staan per speler in `config/smartphone-client.json`.

## Hoe het veilig blijft

- Elk pakket van client naar server wordt opnieuw gecontroleerd: zit de telefoon in de hand,
  geldt er een cooldown, zijn de invoerwaarden geldig.
- Geld verplaatst altijd binnen één SQL-transactie met `UPDATE … WHERE balance >= ?`.
  Een saldo kan daardoor nooit negatief worden of twee keer uitgegeven worden.
- Marktplaats: het item wordt eerst uit de inventaris gehaald en daarna pas opgeslagen. Een koop is atomair
  (de status gaat van `ACTIVE` naar `SOLD` in dezelfde transactie als de betaling). Items voor
  offline spelers worden precies één keer uitgeleverd (`DELETE … RETURNING`).
- Foto's: de server accepteert alleen echte JPEG's van maximaal 320×320 en 60 kB. Je kunt een foto
  alleen bekijken als je de eigenaar bent of in het gesprek zit waarin hij gedeeld is.
- Vaste overboekingen en rente worden verwerkt bij de wisseling van Minecraft-dag. Daarbij worden
  maximaal 7 gemiste dagen ingehaald.

## Bouwen

```
./gradlew build          # jars in fabric/build/libs/ en neoforge/build/libs/
./gradlew runClient      # dev-client
./gradlew runServer      # dev-server
```

**Opbouw:** alle code staat één keer in `common/` en komt in beide jars. `fabric/` en `neoforge/` bevatten alleen de
opstartklassen. Wat per loader verschilt loopt via `nl.smartphonemod.platform` (`Platform`, `Events`, `Net`) en
`nl.smartphonemod.client.platform.ClientPlatform`. Een nieuwe functie hoort dus in `common/`; importeer daar nooit iets
van `net.fabricmc` of `net.neoforged`. Nieuwe blokken en items registreer je in `registry/`, nieuwe pakketten in `ModNetworking`
(elke pakketnaam mag maar één keer voorkomen, ook niet in de andere richting).
Vereist JDK 25.

## Projectindeling

- `server/`: `PhoneDatabase` (SQLite, schema-versie 9 met automatische migratie), plus
  `BankService`, `EconomyService` (vaste opdrachten en rente), `MessageService`, `GpsService`,
  `MarketService`, `PhotoService`, `EmergencyService` en `AdminCommands`.
- `network/`: `C2S`- en `S2C`-payloads. Foto's gaan via `registerLarge`.
- `client/phone/`: `PhoneScreen` (frame, animaties, app-stack) en `PhoneApp`. Elke app staat in `apps/`.
- `client/ui/`: `UiKit` (widgets in iOS-stijl) en `PhoneField`.
- `client/hud/Notifications`: pop-ups, geluiden, het badge op je HUD en het navigatiekompas.
- `storage/`: `StorageHubBlock`/`StorageHubBlockEntity` (onthoudt gekoppelde posities, eigenaar en naam),
  `LinkerItem` (de Koppeltool), `StorageNetwork` (lezen, uitnemen en opslaan, op de serverthread),
  `StorageMenu` (inventaris-slots plus netwerk via eigen pakketten) en `StorageService` (koppelen, toegang,
  openen op afstand, hub-register in de database, deeltjes). Het scherm is `client/screen/StorageScreen`,
  de telefoon-app `client/phone/apps/StorageApp`.
- `parkour/`: `Course` (start, checkpoints, finish als JSON in de database), `ParkourService` (runs, races,
  ranglijst, hologram) en `ParkourCommands`. Telefoon: `ParkourApp` en `ParkourCourseApp`.
- `cctv/`: `CctvCameraBlock`/`CctvCameraBlockEntity`, `CctvService` (meekijken, chunk-tickets, lijst/hernoemen),
  `CctvRecorder` (30-secondenbuffer in het geheugen, export als gecomprimeerde blob) en `CctvPerms`.
  Client: `client/cctv/CctvView`, `CctvScreen`, `CctvReplay` (afspelen met nep-entities), `CctvClips`
  (.cctv-bestanden) en `CctvMp4` (JCodec, zit in de jar). Protocolversie 11.
