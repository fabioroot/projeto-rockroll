/**
 * Rastreio Antifurto — Backend (Google Apps Script)
 * Criado por Fabio Paes
 *
 * Recebe os dados do app (localização + foto), grava uma linha na planilha
 * e salva a foto no Google Drive.
 *
 * COMO USAR (resumo — passo a passo completo no README):
 *   1. Troque SECRET por um segredo seu (o MESMO que você vai digitar no app).
 *   2. Execute a função setup() UMA vez (menu Executar) e autorize.
 *      Ela cria a planilha e a pasta de fotos e preenche os IDs abaixo no log.
 *   3. Cole os IDs em SHEET_ID e FOLDER_ID.
 *   4. Implantar > Nova implantação > App da Web:
 *         Executar como: Eu
 *         Quem tem acesso: Qualquer pessoa
 *      Copie a URL do app da Web e cole no aplicativo Android.
 */

// ===================== CONFIGURAÇÃO =====================
var SECRET    = "TROQUE-ESTE-SEGREDO";   // igual ao do app
var SHEET_ID  = "";                       // preenchido após setup()
var FOLDER_ID = "";                       // preenchido após setup()
var SHEET_TAB = "Rastreios";
// ========================================================

/** Executar manualmente UMA vez para criar a planilha e a pasta de fotos. */
function setup() {
  var ss = SpreadsheetApp.create("Rastreio Antifurto — Dados");
  var sheet = ss.getActiveSheet();
  sheet.setName(SHEET_TAB);
  sheet.appendRow([
    "Data/Hora", "Dispositivo", "Latitude", "Longitude",
    "Precisão (m)", "Bateria (%)", "Mapa", "Foto", "Nota"
  ]);
  sheet.setFrozenRows(1);

  var folder = DriveApp.createFolder("Rastreio Antifurto — Fotos");

  Logger.log("================ COPIE ESTES VALORES ================");
  Logger.log("SHEET_ID  = " + ss.getId());
  Logger.log("FOLDER_ID = " + folder.getId());
  Logger.log("Planilha: " + ss.getUrl());
  Logger.log("Pasta de fotos: " + folder.getUrl());
  Logger.log("=====================================================");
}

/** Endpoint principal: o app envia um POST com JSON. */
function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return json({ ok: false, error: "sem corpo" });
    }
    var data = JSON.parse(e.postData.contents);

    if (String(data.secret) !== String(SECRET)) {
      return json({ ok: false, error: "segredo invalido" });
    }

    var tz = Session.getScriptTimeZone();
    var when = data.ts ? new Date(Number(data.ts)) : new Date();
    var whenStr = Utilities.formatDate(when, tz, "dd/MM/yyyy HH:mm:ss");

    var lat = (data.lat === null || data.lat === undefined) ? "" : data.lat;
    var lng = (data.lng === null || data.lng === undefined) ? "" : data.lng;
    var acc = (data.accuracy === null || data.accuracy === undefined) ? "" : data.accuracy;

    var mapsLink = (lat !== "" && lng !== "")
      ? "https://www.google.com/maps?q=" + lat + "," + lng
      : "";

    // Salva a foto, se veio.
    var photoLink = "";
    if (data.photo) {
      try {
        var bytes = Utilities.base64Decode(data.photo);
        var name = (data.device || "device") + "_" +
                   Utilities.formatDate(when, tz, "yyyyMMdd_HHmmss") + ".jpg";
        var blob = Utilities.newBlob(bytes, "image/jpeg", name);
        var folder = FOLDER_ID ? DriveApp.getFolderById(FOLDER_ID) : DriveApp.getRootFolder();
        var file = folder.createFile(blob);
        photoLink = file.getUrl();
      } catch (perr) {
        photoLink = "ERRO foto: " + perr;
      }
    }

    var sheet = getSheet();
    sheet.appendRow([
      whenStr, data.device || "", lat, lng, acc,
      (data.battery === undefined ? "" : data.battery),
      mapsLink, photoLink, data.note || ""
    ]);

    return json({ ok: true, maps: mapsLink, photo: photoLink });
  } catch (err) {
    return json({ ok: false, error: String(err) });
  }
}

/** Abrir a URL no navegador mostra a última posição registrada. */
function doGet(e) {
  try {
    var sheet = getSheet();
    var last = sheet.getLastRow();
    if (last < 2) {
      return HtmlService.createHtmlOutput("Rastreio Antifurto — backend ativo. Nenhum registro ainda.");
    }
    var row = sheet.getRange(last, 1, 1, 9).getValues()[0];
    var html = "<h3>Rastreio Antifurto — último registro</h3>" +
      "<p><b>Quando:</b> " + row[0] + "</p>" +
      "<p><b>Aparelho:</b> " + row[1] + "</p>" +
      "<p><b>Bateria:</b> " + row[5] + "%</p>" +
      (row[6] ? "<p><a href='" + row[6] + "' target='_blank'>Abrir no Google Maps</a></p>" : "") +
      (row[7] ? "<p><a href='" + row[7] + "' target='_blank'>Ver foto</a></p>" : "") +
      "<hr><small>Criado por Fabio Paes</small>";
    return HtmlService.createHtmlOutput(html);
  } catch (err) {
    return HtmlService.createHtmlOutput("Erro: " + err);
  }
}

function getSheet() {
  var ss = SHEET_ID ? SpreadsheetApp.openById(SHEET_ID) : SpreadsheetApp.getActiveSpreadsheet();
  var sheet = ss.getSheetByName(SHEET_TAB);
  if (!sheet) {
    sheet = ss.insertSheet(SHEET_TAB);
    sheet.appendRow([
      "Data/Hora", "Dispositivo", "Latitude", "Longitude",
      "Precisão (m)", "Bateria (%)", "Mapa", "Foto", "Nota"
    ]);
    sheet.setFrozenRows(1);
  }
  return sheet;
}

function json(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
