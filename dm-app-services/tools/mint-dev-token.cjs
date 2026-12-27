#!/usr/bin/env node
/*
 * Mints an RS256 access token shaped like dm-identity-app-service's, for local testing of a single service without
 * running dm-identity-app-service. Start the service with DM_JWT_PUBLIC_KEY set to the matching public key.
 *
 *   node dm-app-services/tools/mint-dev-token.cjs --key dev-private.pem --sub 1 --roles CUSTOMER
 *   node dm-app-services/tools/mint-dev-token.cjs --key dev-private.pem --sub 9001 --roles ADMIN --perms "*" --name "Aina Rahman"
 *
 * Generate a throwaway key pair (never commit it, never use it outside your machine):
 *   node dm-app-services/tools/mint-dev-token.cjs --generate <folder>
 *
 * Options: --iss (default https://auth.dailymarket.com.my) --aud (default dm-api) --ttl seconds (default 3600)
 */
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const args = {};
for (let i = 2; i < process.argv.length; i++) {
  const a = process.argv[i];
  if (a.startsWith('--')) args[a.slice(2)] = process.argv[i + 1] && !process.argv[i + 1].startsWith('--') ? process.argv[++i] : true;
}

if (args.generate) {
  const dir = args.generate === true ? '.' : args.generate;
  const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, 'dev-private.pem'), privateKey.export({ type: 'pkcs8', format: 'pem' }));
  fs.writeFileSync(path.join(dir, 'dev-public.pem'), publicKey.export({ type: 'spki', format: 'pem' }));
  console.log(`Wrote ${path.join(dir, 'dev-private.pem')} and dev-public.pem`);
  process.exit(0);
}

if (!args.key || !args.sub) {
  console.error('Usage: --key <private.pem> --sub <userId> [--roles CUSTOMER|ADMIN] [--perms a,b] [--name "..."]');
  process.exit(2);
}

const b64url = (buf) => Buffer.from(buf).toString('base64').replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
const now = Math.floor(Date.now() / 1000);
const header = { alg: 'RS256', typ: 'JWT', kid: 'dev' };
const payload = {
  iss: args.iss || 'https://auth.dailymarket.com.my',
  aud: [args.aud || 'dm-api'],
  sub: String(args.sub),
  uid: args.uid || crypto.randomUUID(),
  name: args.name || 'Dev User',
  roles: String(args.roles || 'CUSTOMER').split(',').filter(Boolean),
  perms: args.perms ? String(args.perms).split(',').filter(Boolean) : [],
  iat: now,
  exp: now + Number(args.ttl || 3600),
  jti: crypto.randomUUID(),
};
const input = `${b64url(JSON.stringify(header))}.${b64url(JSON.stringify(payload))}`;
const signature = crypto.sign('RSA-SHA256', Buffer.from(input), fs.readFileSync(args.key));
process.stdout.write(`${input}.${b64url(signature)}\n`);
