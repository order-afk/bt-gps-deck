#!/usr/bin/env bash
# Emir runs this once, on his own computer: it makes the key for releases and stores it on GitHub, where only main may use it.
#
#     scripts/setup-release-key.sh [folder for the key, outside of this repository]
#
# It needs `keytool` (part of Java) and `gh`, signed in as the owner. The password is typed here, and goes nowhere but into the key and GitHub.
# If the folder has the key already, that one is stored again. A new key could not update what an old one has signed.
set -euo pipefail
repo=order-afk/bt-gps-deck
root="$(cd "$(dirname "$0")/.." && pwd -P)"

for tool in keytool gh; do
    command -v "$tool" > /dev/null || { echo "Önce '$tool' kurulmalı." >&2; exit 1; }
done
gh auth status > /dev/null 2>&1 || { echo "Önce 'gh auth login' ile GitHub'a gir." >&2; exit 1; }

folder="${1:-$HOME/bt-gps-deck-anahtar}"
mkdir -p "$folder"
folder="$(cd "$folder" && pwd -P)"
if [[ "$folder/" == "$root/"* ]]; then
    echo "Anahtar repo klasörünün içinde duramaz. Başka bir klasör ver." >&2
    exit 1
fi
key="$folder/bt-gps-deck-release.jks"

if [[ -e "$key" ]]; then
    echo "Var olan anahtar kullanılacak: $key"
    read -rsp "Şifresi: " KEYSTORE_PASSWORD; echo
    export KEYSTORE_PASSWORD
else
    # Also when GitHub cannot be asked: better no key than a second one.
    stored="$(gh secret list --repo "$repo" --env release 2>&1)" || [[ "$stored" == *"404"* ]] || { echo "$stored" >&2; exit 1; }
    if [[ "$stored" == *RELEASE_KEYSTORE_BASE64* ]]; then
        echo "GitHub'da zaten bir anahtar var, ama $folder içinde yok. Yedeğini oraya koy ve yeniden dene." >&2
        echo "Yeni bir anahtarla yayımlanmış uygulamalar güncellenemez." >&2
        exit 1
    fi
    read -rsp "Yeni şifre (en az 12 karakter): " KEYSTORE_PASSWORD; echo
    ((${#KEYSTORE_PASSWORD} >= 12)) || { echo "Şifre çok kısa." >&2; exit 1; }
    read -rsp "Bir kez daha: " again; echo
    [[ "$KEYSTORE_PASSWORD" == "$again" ]] || { echo "İki şifre aynı değil." >&2; exit 1; }
    export KEYSTORE_PASSWORD
    (umask 077 && keytool -genkeypair -keystore "$key" -storepass:env KEYSTORE_PASSWORD -alias bt-gps-deck \
        -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=bt-gps-deck")
fi
keytool -list -keystore "$key" -storepass:env KEYSTORE_PASSWORD -alias bt-gps-deck > /dev/null || {
    echo "Anahtar okunamadı. Şifre doğru mu?" >&2
    exit 1
}

# First the place that only main can reach, then the secrets.
gh api --silent -X PUT "repos/$repo/environments/release" --input - <<< \
    '{"deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}}'
branches() { gh api "repos/$repo/environments/release/deployment-branch-policies" --jq '.branch_policies[].name'; }
[[ "$(branches)" == main ]] || gh api --silent -X POST "repos/$repo/environments/release/deployment-branch-policies" -f name=main
if [[ "$(branches)" != main ]]; then
    echo "'release' ortamı yalnız main'e açık değil. GitHub > Settings > Environments > release altında düzelt ve yeniden dene." >&2
    exit 1
fi
base64 < "$key" | tr -d '\n' | gh secret set RELEASE_KEYSTORE_BASE64 --repo "$repo" --env release
printf '%s' "$KEYSTORE_PASSWORD" | gh secret set RELEASE_KEYSTORE_PASSWORD --repo "$repo" --env release

echo
echo "Hazır. Şimdi yedekle, çünkü anahtar kaybolursa hiçbir uygulama güncellenemez:"
echo "  - $key dosyasını iki ayrı yere kopyala, örneğin bir USB belleğe."
echo "  - Şifreyi bir şifre yöneticisine yaz, dosyanın yanına değil."
