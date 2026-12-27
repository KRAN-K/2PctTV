'use strict';
/** Puts the sign-in settings from the build machine into the app. Without them, people can enter their own in the app. */
const fs = require('node:fs');
const path = require('node:path');
const { env } = process;
const config = { supabaseUrl: env.SUPABASE_URL || '', supabaseKey: env.SUPABASE_ANON_KEY || '', traktId: env.TRAKT_CLIENT_ID || '', traktSecret: env.TRAKT_CLIENT_SECRET || '' };
if (/service_role|^sb_secret_/.test(config.supabaseKey) || Buffer.from(config.supabaseKey.split('.')[1] || '', 'base64url').toString().includes('service_role')) {
  throw new Error('SUPABASE_ANON_KEY holds a private key. Use the publishable or anon key.');
}
fs.writeFileSync(path.join(__dirname, 'build-config.json'), JSON.stringify(config));
console.log(`Google sign-in: ${config.supabaseUrl && config.supabaseKey ? 'included' : 'not set'}. Trakt sign-in: ${config.traktId && config.traktSecret ? 'included' : 'not set'}.`);
