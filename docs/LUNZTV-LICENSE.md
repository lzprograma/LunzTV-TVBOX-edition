# LunzTV — emissão e validação de licenças

O LunzTV usa tokens offline assinados digitalmente com **ECDSA P-256 / SHA-256**. O emissor no Termux guarda a chave privada; o APK contém apenas a chave pública e valida assinatura, versão, tipo e expiração.

## Gerar tokens no Termux

O utilitário está em `tools/lic.py`. Coloque `lunz_private.pem` ao lado do script e instale a dependência:

```sh
pkg update
pkg install python python-cryptography

Se o pacote python-cryptography não estiver disponível na versão do repositório:
python -m pip install cryptography
```

Licença mensal de 30 dias:

```sh
python lic.py
```

Licença permanente:

```sh
python lic.py --tipo PERMANENTE
```

Mensal de 90 dias:

```sh
python lic.py --tipo MENSAL --dias 90
```

Copie o token completo iniciado por `lunz-` para a tela de ativação do aplicativo. O emissor mantém um registro local em `licencas_emitidas.jsonl`.

## Proteção da chave privada

**Nunca envie `lunz_private.pem` a clientes e nunca a adicione ao GitHub.** Ela permite emitir novas licenças. O APK precisa apenas da chave pública, que não é secreta.

O pacote privado `LunzTV-Licencas-Termux.zip` entregue ao administrador inclui o script, a chave privada correspondente à chave pública embutida nesta versão e as instruções para Termux. Guarde esse arquivo de forma segura e não o distribua junto com o APK.

## Limitações do modo offline

- A assinatura impede que alguém invente ou altere um token sem a chave privada.
- Licenças mensais expiram conforme o relógio local do dispositivo. Um aparelho com data adulterada pode atrasar essa expiração.
- Tokens não são vinculados ao hardware: o mesmo token pode ser copiado para outro aparelho.
- Não existe revogação remota nem consulta de uso. Para isso, será necessário um servidor HTTPS de ativação.
- Instalações antigas já ativadas com a barreira anterior são preservadas ao atualizar. O código simples de quatro dígitos não é aceito como uma nova licença.

## Formato

O token contém payload JSON versionado, codificado em Base64 URL-safe, seguido de uma assinatura ECDSA. O app verifica a assinatura antes de confiar nos campos do payload.
