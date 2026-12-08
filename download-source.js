const fs = require("fs");
const https = require("https");

const url = "https://raw.githubusercontent.com/stefcuber14-alt/Meteostation/main/index.html";
const output = "index.html";

function download(address, redirects = 0) {
  if (redirects > 5) throw new Error("Слишком много перенаправлений.");
  return new Promise((resolve, reject) => {
    https.get(address, response => {
      if ([301, 302, 307, 308].includes(response.statusCode) && response.headers.location) {
        response.resume();
        return resolve(download(new URL(response.headers.location, address).toString(), redirects + 1));
      }
      if (response.statusCode !== 200) {
        response.resume();
        return reject(new Error("GitHub вернул HTTP " + response.statusCode));
      }
      const chunks = [];
      response.on("data", chunk => chunks.push(chunk));
      response.on("end", () => {
        const content = Buffer.concat(chunks);
        if (!content.toString("utf8").includes("<!DOCTYPE html>")) {
          return reject(new Error("Полученный файл не похож на HTML-страницу."));
        }
        fs.writeFileSync(output, content);
        console.log("Готово: index.html загружен из репозитория MeteoStation.");
        resolve();
      });
    }).on("error", reject);
  });
}

download(url).catch(error => {
  console.error("Не удалось получить index.html:", error.message);
  process.exit(1);
});
