# LunzTV — licenças de seis dígitos

O aplicativo aceita códigos numéricos de exatamente seis dígitos. O emissor em
`scripts/generate_licenses.py` usa o gerador criptográfico do Python e mantém o histórico
em `scripts/issued_licenses.json`, recusando códigos já emitidos.

## Emitir no Termux

Clone o repositório e execute:

```sh
pkg install python git
git clone https://github.com/lzprograma/LunzTV-TVBOX-edition.git
cd LunzTV-TVBOX-edition
python scripts/generate_licenses.py
# ou: python scripts/generate_licenses.py --count 20
```

O script atualiza `GeneratedActivationCodes.kt`. Esse arquivo precisa entrar no APK:
faça commit/push da alteração e gere uma nova compilação. Um APK já instalado não recebe
automaticamente códigos emitidos depois de sua compilação.

## Prazo

Após a primeira ativação, o app grava localmente a data de expiração em um mês-calendário
e verifica o prazo ao iniciar, inclusive sem internet. O relógio do aparelho é usado; se
for detectado retrocesso do relógio em relação ao último horário observado, o app bloqueia
a ativação local.

## Limitações que não devem ser escondidas

Sem servidor, um app offline não consegue saber a hora real nem consultar um registro global
de códigos usados. A proteção contra retrocesso é uma barreira básica, não inviolável:
reinstalação, restauração de dados, alteração avançada do relógio ou modificação do APK
podem contorná-la. Códigos de seis dígitos têm apenas um milhão de combinações possíveis.
O histórico do emissor garante que o script não repita códigos enquanto o arquivo
`issued_licenses.json` for preservado; ele não impede que um código seja compartilhado
ou usado em vários aparelhos.
