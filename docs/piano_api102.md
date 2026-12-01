# Passaggio di Oxydian alle API Xposed 102 — studio e piano (2026-12-01)

## Come siamo oggi
- API vecchie (`de.robv.android.xposed`, api-82), ingresso `assets/xposed_init`.
- 98 file su 282 le usano. Circa 530 punti di aggancio, circa 470 usi di `XposedHelpers`.
- Sostituzione di risorse: 52 `setReplacement` e 1 `hookLayout` in 12 file (31 in `MonetFreeze`).
- Telefoni: OP12 LSPosed 2.2.2 (7956), OP10 LSPosed 2.2.1 (7943).

## Cosa chiede l'API 102 (fonti ufficiali)
- Chi punta alla 102 **non può più usare** le API vecchie: o tutto o niente.
- La sostituzione di risorse (XResources, layout) **non esiste più**.
- Ingresso e dati del modulo in `META-INF/xposed/` (`java_init.list`, `module.prop`, `scope.list`).
- Agganci con un modello diverso (catena di intercettazione); `XposedHelpers` non c'è più.
- `XSharedPreferences` va sostituito con le preferenze remote.
- Il modulo non viene più caricato dentro la sua stessa app.

## Cosa non è chiaro
- Quali versioni di LSPosed (o altri framework) implementano la 102: nelle fonti ufficiali non c'è.
- Non ho trovato una data di rimozione delle API vecchie.
- La libreria ufficiale di aiuto (`libxposed/helper`) non risulta ancora pubblicata.

## Piano a pezzi
1. **Prova piccola** (solo OP10): un modulino di prova con la 102, per vedere che il framework lo carica. Oxydian non si tocca.
2. **Ponte nostro**: classi nostre con la stessa forma di `XposedHelpers`/`XC_MethodHook`, ma sopra le API nuove. Così nei 98 file cambiano soprattutto le righe in alto.
3. **Risorse**: riscrivere le 53 sostituzioni (aggancio dei metodi di `Resources`, oppure overlay del Theme).
4. **Impostazioni e avvio**: preferenze remote, nuovo ingresso, elenco delle app.
5. **Prove**: prima OP10, poi OP12, con la copia dell'APK di prima pronta. Attenzione a SystemUI.
6. **Rilascio**: solo quando tutto è provato; dire agli utenti che serve un framework recente.

## Rischi
- Chi ha un framework vecchio perde il modulo.
- Errori in SystemUI possono far ripartire il telefono in modalità sicura.
- Lavoro lungo: da fare su un ramo separato, il ramo principale resta pubblicabile.

## Fonti
- https://github.com/libxposed/api
- https://github.com/libxposed/api/pull/62
- https://github.com/LSPosed/LSPosed/wiki/Develop-Xposed-Modules-Using-Modern-Xposed-API
- https://github.com/libxposed/helper
