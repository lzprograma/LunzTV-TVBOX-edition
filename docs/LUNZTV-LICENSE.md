# LunzTV — código numérico de ativação (6 dígitos)

O usuário digita somente seis números. O emissor Python gera o código com o CSPRNG do sistema
(`secrets.randbelow`), registra seu SHA-256 na API e associa o código a um recibo assinado
com **ECDSA P-256 / SHA-256**. O APK contém apenas a chave pública.

## Como emitir no Termux

1. Coloque a chave privada `lunz_private.pem` em `tools/`. Ela deve corresponder à chave pública
   já incorporada ao app. Não a envie ao GitHub nem aos usuários.
2. Configure no ambiente do Termux a chave administrativa da API como `LUNZTV_ADMIN_KEY`.
   Ela é criada nas variáveis de ambiente do projeto Vercel `lunztv-license-api`.
3. Instale os requisitos e execute:

```sh
pkg update
pkg install python python-cryptography git
git clone https://github.com/lzprograma/LunzTV-TVBOX-edition.git
cd LunzTV-TVBOX-edition
cd tools
python lic.py
```

O script solicita a chave administrativa, caso a variável de ambiente não esteja definida.
Para gerar vários códigos ou alterar o prazo:

```sh
python lic.py --count 10
python lic.py --dias 30
```

O padrão é uma licença de 30 dias. O emissor imprime os códigos de seis dígitos e mantém
`tools/licencas_emitidas.jsonl` com os hashes SHA-256, nunca com os códigos em texto puro.
A API é a autoridade global de unicidade: cada hash ocupa um caminho fixo no Blob privado e
a gravação recusa sobrescrita. Se houver colisão, o emissor tenta outro número.

## Configuração obrigatória da API

O projeto Vercel `lunztv-license-api` deve ter:

- um Vercel Blob privado conectado ao projeto (cria `BLOB_READ_WRITE_TOKEN`);
- `LUNZTV_ADMIN_KEY` como variável secreta nos ambientes Production e Preview;
- o código de produção publicado no domínio `https://lunztv-license-api.vercel.app`.

A API `POST /api/issue` só aceita chamadas com a chave administrativa. O app usa
`POST /api/validate`; códigos inválidos não revelam se uma licença específica existe.
O endpoint aplica limite de tentativas por IP (8 tentativas por janela de 15 minutos).

## Como o app valida e funciona offline

Na primeira ativação, o app envia os seis dígitos por HTTPS. A API localiza o registro pelo
SHA-256 do código e devolve o recibo assinado. O app verifica a assinatura ECDSA/SHA-256 com
a chave pública embutida e salva o recibo no dispositivo. Depois disso, não precisa consultar
a API: verifica a assinatura e a data de expiração localmente, inclusive sem internet. Ao
expirar, o app bloqueia o acesso e solicita um novo código.

## Limites de segurança — importantes

Um código numérico de seis dígitos tem no máximo 1.000.000 combinações (cerca de 20 bits).
Não existe algoritmo que transforme seis dígitos em uma senha criptograficamente impossível
de adivinhar. O emissor usa aleatoriedade criptográfica uniforme; a reserva global impede
repetições; o servidor limita tentativas; e o recibo longo assinado mantém a integridade e a
validade offline. O limite por IP é uma barreira de mitigação, não uma garantia contra ataques
distribuídos.

A validade offline depende do relógio do aparelho. O app detecta retrocesso simples em relação
ao último horário observado, mas nenhum aplicativo completamente offline consegue obter uma
hora confiável de um servidor depois da ativação. Reinstalar ou apagar os dados locais também
remove o recibo salvo; nesse caso é necessário emitir outro código. O código pode ser usado
em mais de um aparelho enquanto estiver válido; não há vínculo de hardware nesta versão.

## Chave privada

A chave privada ECDSA usada pelo emissor é confidencial e deve ficar somente com o administrador.
O APK contém apenas a chave pública. Se a chave privada for perdida, será necessário gerar um
novo par e atualizar a chave pública no app antes de emitir novas licenças.
