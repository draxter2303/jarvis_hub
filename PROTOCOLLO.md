# Protocollo dati di Jarvis Hub

Jarvis Hub raccoglie i dati delle app Jarvis e li rende disponibili a Claude e alle future app `.exe`.

```
 Jarvis Focus ───┐                         ┌──► Claude (riassunto condiviso, oppure file su Google Drive)
 Diario allen. ──┼──► JARVIS HUB ──────────┼──► jarvis_hub.json sincronizzato (Drive → cartella sul PC)
 Google Calendar ┤    (telefono)           └──► Server Wi-Fi  http://IP:8765/api/v1/...  (app .exe)
 PC (.exe) ──────┘  ◄── POST /api/v1/packet
```

Ci sono due formati:

- **`jarvis.packet/1`**: quello che le app **mandano** all'hub.
- **`jarvis.hub/1`**: quello che l'hub **esporta**, cioè tutte le fonti più i riassunti calcolati.

---

## 1. Pacchetto `jarvis.packet/1`

```json
{
  "schema": "jarvis.packet/1",
  "source": "focus",
  "app": "Jarvis Focus",
  "app_version": "1.1",
  "sent_at": 1764770000000,
  "snapshot": { "...": "stato attuale completo" },
  "snapshot_merge": false,
  "events": [ { "id": "f_1764770000000", "type": "session", "start": 1764770000000, "...": "..." } ],
  "delete": [ "id_da_togliere" ]
}
```

| Campo | Obbligatorio | Regola |
|---|---|---|
| `schema` | sì | Deve iniziare con `jarvis.packet/` |
| `source` | sì | Nome della fonte, `[a-z0-9_-]`, massimo 32 caratteri. Nomi noti: `focus`, `training`, `plan`, `sveglia`, `voce`; dal PC `focus_pc`, `studio`, `voce_pc`. Qualsiasi altro nome viene salvato come fonte generica |
| `snapshot` | uno tra snapshot, events, delete | **Sostituisce** lo stato precedente della fonte. Con `"snapshot_merge": true` aggiorna solo le chiavi presenti |
| `events` | | Gli eventi vengono **aggiunti o sostituiti in base a `id`**: rimandarli non crea doppioni. L'hub tiene i 3000 più recenti per fonte |
| `delete` | | Elenco di `id` di eventi da togliere |
| `app`, `app_version`, `sent_at` | no | Informazioni mostrate nella dashboard |

L'hub ordina gli eventi per data. La prende da `start` (o `t`, `time`), in millisecondi (accetta anche i secondi), oppure da `date` (`aaaa-mm-gg`).

Puoi mandare più pacchetti insieme in un array JSON `[ {...}, {...} ]` oppure in `{"packets": [ ... ]}`. Ogni invio può pesare al massimo 4 MB, ma via provider conviene restare sotto i 500 KB (limite Binder di Android): manda solo gli eventi nuovi.

### Formati consigliati per fonte

L'hub usa questi campi per la dashboard e per il riassunto a Claude. Tutti gli altri campi vengono comunque conservati ed esportati.

**Fonti delle app del PC** (dalla versione 1.2 dell'hub)
- `focus_pc` (Jarvis Focus PC): stesso formato di `focus`. L'hub somma telefono e PC in statistiche, grafici e riassunto; le sessioni `mirror` (il PC segue una sessione del telefono) non si contano due volte.
- `studio` (Jarvis Studio Link): progressi del sistema di studio in Claude Code (esami, domande, ripassi, simulazioni). Compare nella scheda STUDIO e in `derived.archive`.
- `voce_pc` (Jarvis Voce PC): eventi `note` con `text`, più lo stato e il consumo di token. Le note di `voce` e `voce_pc` sono in `derived.notes`.

**`focus` (Jarvis Focus)**
```json
{
  "snapshot": {
    "goal_min": 300,
    "streak": 4,
    "days": { "2026-12-03": { "Fisica": 3600, "Chimica": 1800 } },
    "sessions_by_day": { "2026-12-03": 2 },
    "distractions_by_day": { "2026-12-03": 1 },
    "running": { "title": "Studio 2h", "subject": "Fisica", "phase": "FOCUS", "ends_at": 1764773600000 }
  },
  "events": [
    { "id": "f_1764770000000", "type": "session", "start": 1764770000000, "end": 1764777200000,
      "title": "Studio 2h", "subject": "Fisica", "kind": "studio2h",
      "focus_sec": 6000, "completed": true, "distractions": 1 }
  ]
}
```
`days` contiene i secondi per giorno e materia: è lo stesso oggetto che Focus salva già in `Store` (chiave `focus`). Se manca, l'hub calcola i totali dagli eventi `session`.

**`training` (Diario allenamenti)**
Gli eventi sono le sessioni del Diario così come sono (`id` `s_...`, `date`, `day`, `start`, `end`, `dur`, `rpe`, `note`, `week`, `entries`, `sets`, `prs`).
```json
{
  "snapshot": { "plan_start": "2026-11-16", "week": 3, "goals": { "fl_full": 8 },
                "lib": { "c_xyz": { "name": "Esercizio creato da me", "type": "wr" } } },
  "snapshot_merge": true,
  "events": [ { "id": "s_1764760000000", "date": "2026-12-03", "day": 4, "dur": 6600, "rpe": 8,
                "entries": { "fl_full": [ { "v": { "t": "5" } } ] }, "sets": 1, "prs": ["fl_full"] } ]
}
```
`lib` serve solo per gli esercizi che hai creato tu: quelli della scheda l'hub li conosce già per nome.

**`plan` (futura app di pianificazione)**
È lo stesso formato che l'hub produce leggendo Google Calendar (fonte `calendar`). Se c'è `plan`, la dashboard usa quella al posto del calendario.
```json
{
  "snapshot": {
    "week_start": "2026-11-30",
    "days": [
      { "date": "2026-12-03", "weekday": "GIO", "items": [
        { "start": "13:00", "end": "15:00", "title": "Studio Fisica", "tag": "studio", "jarvis": true }
      ] }
    ]
  }
}
```
`tag` può valere `studio`, `allenamento`, `routine` o `altro`. Se manca, l'hub lo deduce dal titolo.

---

## 2. Mandare dati dal telefono (app Android)

### Provider (il canale principale)

Copia `integrazione/JarvisHubLink.java` nell'app e cambia la riga `package`. Poi:

```java
JSONObject p = JarvisHubLink.packet("focus", "Jarvis Focus", "1.1");
p.put("snapshot", snapshot);
p.put("events", new JSONArray().put(sessione));
JarvisHubLink.sendAsync(context, p);   // non blocca e non lancia mai eccezioni
```

Sotto c'è `ContentResolver.call(content://com.draxter.jarvishub.data, "packet", json, null)`, che restituisce un `Bundle` con `status` = `ok` | `pending` | `error` e `message`.

- **Autorizzazione:** `com.draxter.jarvisfocus`, `com.draxter.jarvissveglia`, `it.draxter.diario` e `com.draxter.jarvisplan` sono già autorizzate. Ogni altra app riceve `pending` e compare nella dashboard con i pulsanti AUTORIZZA e BLOCCA.
- **Android 11+:** l'app che manda i dati, se ha `targetSdk` 30 o superiore (come Jarvis Focus), deve dichiarare nel manifest:
  ```xml
  <queries>
      <provider android:authorities="com.draxter.jarvishub.data" />
  </queries>
  ```
- Anche **leggere** funziona: `query(content://com.draxter.jarvishub.data/snapshot)` restituisce una riga con la colonna `json` (l'esportazione completa), e `/summary` restituisce la colonna `text`.

### Dove agganciarlo nelle app esistenti

**Jarvis Focus.** In `Store.endSession(completed)`, dopo aver salvato:
```java
JSONObject ev = new JSONObject();
ev.put("id", "f_" + sessionStart());
ev.put("type", "session");
ev.put("start", sessionStart());
ev.put("end", System.currentTimeMillis());
ev.put("title", title());
ev.put("subject", subject());
ev.put("kind", kind());
ev.put("focus_sec", sessionFocusSec());
ev.put("completed", completed);
ev.put("distractions", distractions());
JSONObject snap = new JSONObject();
snap.put("goal_min", goalMin());
snap.put("streak", streak());
snap.put("days", obj("focus"));
snap.put("sessions_by_day", obj("sessions"));
snap.put("distractions_by_day", obj("distr"));
JSONObject p = JarvisHubLink.packet("focus", "Jarvis Focus", BuildConfig.VERSION_NAME);
p.put("snapshot", snap);
p.put("events", new JSONArray().put(ev));
JarvisHubLink.sendAsync(appCtx, p); // appCtx: il Context ricevuto dal costruttore di Store, salvato in un campo
```
Il codice va dentro un `try { ... } catch (JSONException ignored) {}`. Serve anche l'elemento `<queries>` nel manifest.

**Diario allenamenti (WebView).** Nella classe `Bridge` di `MainActivity`:
```java
@JavascriptInterface
public void sendToHub(String json) {
    try { JarvisHubLink.sendAsync(MainActivity.this, new JSONObject(json)); } catch (Exception ignored) {}
}
```
E nell'app web, alla fine di `finishSave` (e con `delete:[id]` in `delsessionYes`):
```js
if (window.AndroidBridge && AndroidBridge.sendToHub) AndroidBridge.sendToHub(JSON.stringify({
  schema: 'jarvis.packet/1', source: 'training', app: 'Diario allenamenti', app_version: '2.3',
  snapshot: { plan_start: state.meta.start, week: curWeek(), goals: state.cfg.goals },
  snapshot_merge: true, events: [s]
}));
```

**Già oggi, senza aggiornare il Diario:** apri Altro › Esporta backup (JSON) e scegli **Jarvis Hub** dalla lista di condivisione. L'hub riconosce il backup (`{"v":2,"sessions":[...]}`) e non crea doppioni.

### Altri canali
- **Condivisione Android:** testo o file `.json` condiviso verso "Invia a Jarvis Hub".
- **Importa file:** pulsante IMPORTA UN FILE .JSON nella dashboard.
- Si possono importare pacchetti, backup del Diario e anche un `jarvis_hub.json`, che serve a ripristinare tutto su un altro telefono.

---

## 3. Server Wi-Fi (per le app .exe)

Si accende dalla dashboard, riquadro **Server Wi-Fi**. Resta attivo con una notifica fissa finché non lo spegni.

| Metodo | Percorso | Codice | Risposta |
|---|---|---|---|
| GET | `/api/v1/ping` | no | nome, versione, elenco endpoint |
| GET | `/api/v1/snapshot` | sì | esportazione `jarvis.hub/1` |
| GET | `/api/v1/summary` | sì | riassunto in italiano (Markdown) |
| GET | `/api/v1/sources/{nome}` | sì | una fonte (`focus`, `training`, `calendar`, ...) |
| POST | `/api/v1/packet` | sì | `{"status":"ok"\|"error","message":...}` |

- **Codice:** header `Authorization: Bearer ABCDE-FGHJK` oppure `?token=ABCDEFGHJK` (il trattino è facoltativo). NUOVO CODICE lo cambia.
- **Porta:** 8765.
- **Scoperta automatica:** manda in broadcast UDP `JARVIS_HUB_DISCOVER` sulla porta 8766 e il telefono risponde `{"app":"Jarvis Hub","port":8765,"device":...}`.
- I dati mandati dal PC compaiono nel registro con provenienza `wifi:IP`.

```bash
curl -H "Authorization: Bearer ABCDE-FGHJK" http://192.168.1.23:8765/api/v1/summary
curl -X POST -H "Authorization: Bearer ABCDE-FGHJK" --data @pacchetto.json http://192.168.1.23:8765/api/v1/packet
```

Un client completo, solo libreria standard Python e trasformabile in `.exe` con PyInstaller, è in `pc/jarvis_hub_client.py`.

---

## 4. Esportazione `jarvis.hub/1`

L'hub la riscrive ogni volta che arrivano dati, ogni 3 ore e a ogni apertura dell'app:
- in `Android/data/com.draxter.jarvishub/files/jarvis_hub.json` e `jarvis_hub.md`;
- nel **file sincronizzato**, se l'hai scelto (per esempio `Jarvis/jarvis_hub.json` su Google Drive: Claude lo legge con il connettore Drive, il PC dalla cartella Drive).

```json
{
  "schema": "jarvis.hub/1",
  "generated_at": "2026-12-03T14:20:00+01:00",
  "generated_at_ms": 1764768000000,
  "hub": { "app": "Jarvis Hub", "version": "1.0", "device": "..." },
  "owner": "Draxter",
  "summary_it": "# Jarvis Hub · dati di Draxter ...",
  "derived": {
    "plan":     { "from": "calendar|plan|none", "today": [], "week": [], "next_week": [], "study_blocks_week": 7, "training_blocks_week": 7 },
    "study":    { "has_data": true, "today_sec": 5400, "goal_min": 300, "week_sec": 12600, "streak_days": 4,
                  "last7": [ { "date": "...", "weekday": "GIO", "sec": 5400 } ], "by_subject_7d": { "Fisica": 3600 } },
    "training": { "has_data": true, "week_count": 3, "week_sec": 19800, "week_avg_rpe": 7.7, "plan_week": 3,
                  "skills": [ { "id": "fl_full", "name": "Front lever", "unit": "s", "best": 5, "last": 5, "goal": 8 } ],
                  "recent": [ { "date": "...", "name": "Front lever", "dur_min": 110, "exercises": [ { "exercise": "...", "sets": "3s · 5s" } ] } ] }
  },
  "sources": { "focus": { "app": "...", "updated_at": 0, "from": "...", "snapshot": {}, "events": [] } }
}
```

`derived` contiene i numeri già calcolati, pronti per un'app. `sources` contiene i dati originali, al massimo 400 eventi per fonte (`events_truncated` dice quanti ne sono stati tolti). `summary_it` è il testo pensato per Claude.

Record delle skill: per le tenute conta il tempo massimo. Per la one arm pull-up conta l'elastico più leggero (meno kg è meglio). Per gli esercizi con carico l'hub usa l'1RM stimato con la formula di Epley.
