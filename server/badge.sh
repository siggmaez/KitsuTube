#!/data/data/com.termux/files/usr/bin/bash
# KitsuTube: give or take away a channel's badge from Termux.
# First time:  pkg install curl
# Then:        bash badge.sh
# The password is asked every time and is kept nowhere.
server=https://kitsutube.sonic-nurali.workers.dev

read -rsp "Пароль: " key; echo
read -rp "Юзернейм канала (без @): " handle
handle=${handle#@}
if [[ ! $handle =~ ^[[:alnum:]._-]{3,30}$ ]]; then echo "Это не похоже на юзернейм"; exit 1; fi

echo "1) creator    Создатель"
echo "2) friend     Друг создателя"
echo "3) supporter  Саппортер"
echo "4) tester     Тестер"
echo "5) helper     Помог с разработкой"
echo "6) player     Шах и мат"
echo "0) убрать все значки"
echo "Значки выдаются по одному; виден из них не больше 4 на выбор хозяина канала."
read -rp "Номер: " n
kinds=(creator friend supporter tester helper player)
case $n in
  0) what=revoke; data="{\"handle\":\"$handle\"}" ;;
  [1-6]) what=grant; data="{\"handle\":\"$handle\",\"kind\":\"${kinds[n-1]}\"}" ;;
  *) echo "Нет такого номера"; exit 1 ;;
esac

# the password goes in through a file descriptor, so other apps cannot read it off the command line
answer=$(curl -sS -m 20 -X POST "$server/admin/api/$what" -H 'content-type: application/json' \
  -H @<(printf 'x-admin: %s' "$key") -d "$data" -w '\n%{http_code}') || { echo "Нет связи с сервером"; exit 1; }
if [[ ${answer##*$'\n'} == 200 ]]; then
  echo "Готово. В приложении значок появится в течение получаса."
else
  echo "Не вышло: ${answer%$'\n'*}"; exit 1
fi
