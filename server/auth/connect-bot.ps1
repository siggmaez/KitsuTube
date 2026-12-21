# Connects the Telegram bot to the deployed worker kitsu-auth. The token is typed by the owner into a hidden
# field, goes to Cloudflare as a secret and to Telegram once; it is not printed and not written to disk.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$url = 'https://kitsu-auth.sonic-nurali.workers.dev'
$secure = Read-Host 'Вставьте токен бота (символы скрыты) и нажмите Enter' -AsSecureString
$token = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)).Trim()
function Call-Bot($method, $body) {
    try {
        Invoke-RestMethod -Method Post -Uri "https://api.telegram.org/bot$token/$method" -ContentType 'application/json' -Body ($body | ConvertTo-Json)
    } catch {
        # the message of the failure can hold the address with the token: only a short word is shown
        throw "Telegram не принял запрос $method (проверьте токен и интернет)"
    }
}
$me = (Call-Bot 'getMe' @{}).result
Write-Host "Бот: @$($me.username)"
$hook = (Call-Bot 'getWebhookInfo' @{}).result.url
if ($hook -and $hook -ne "$url/tg/hook") {
    Write-Host "ВНИМАНИЕ: у бота уже есть другой вебхук: $hook"
    Write-Host 'Если продолжить, тот сервис перестанет получать сообщения бота.'
} elseif (-not $hook) {
    Write-Host 'Вебхука нет. Если какая-то программа (например KitsuStore) читает сообщения бота сама (getUpdates),'
    Write-Host 'после подключения она перестанет их получать.'
}
if ((Read-Host 'Подключить бота? Напишите да') -ne 'да') { Write-Host 'Ничего не изменено.'; exit 1 }
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$secret = -join ($bytes | ForEach-Object { $_.ToString('x2') })
$token | npx wrangler secret put BOT_TOKEN
if ($LASTEXITCODE -ne 0) { throw 'Не удалось сохранить токен в Cloudflare' }
$secret | npx wrangler secret put HOOK_SECRET
if ($LASTEXITCODE -ne 0) { throw 'Не удалось сохранить секрет вебхука' }
Call-Bot 'setWebhook' @{ url = "$url/tg/hook"; secret_token = $secret; allowed_updates = @('message', 'callback_query') } | Out-Null
$token = $null
Write-Host "Готово: бот @$($me.username) подключён. Напишите об этом в чат."
