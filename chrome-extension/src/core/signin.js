// Sign-in, security-check and "allow this app" pages of LinkedIn, Instagram and Facebook. They are always open, whatever
// a rule says: a rule covers a whole domain, so without this it also stops connecting an account to another app.
// Only pages that hold nothing but a form belong here. Where they lead next (a feed, say) is judged as usual.
// Pure functions with no chrome.* calls, so they run in Node tests too.
import { hostFromUrl } from "./rules.js";

const LINKEDIN = [
  /^\/login(\/[a-z-]{2,7})?$/, // the optional part is a language
  /^\/uas\/(login|login-submit|request-password-reset|oauth2\/.+)$/,
  /^\/checkpoint\/(lg|rp|challenge|challengesv\d+)\/.+$/, // signing in, a forgotten password, security checks
  /^\/authwall$/,
  /^\/oauth\/v\d+\/[a-z-]+$/, // "allow this app"
];
const INSTAGRAM = [
  /^\/accounts\/(login|password\/reset)(\/.*)?$/,
  /^\/accounts\/(onetap|suspended)$/, // "save your login info?", which sits between signing in and the next page
  /^\/(challenge|auth_platform|two_factor)(\/.*)?$/,
  /^\/oauth\/authorize(\/.*)?$/,
  /^\/consent$/,
];
const FACEBOOK = [
  /^\/login(\.php)?$/,
  /^\/login\/.+$/,
  /^\/(checkpoint|two_step_verification|two_factor|auth_platform|recover)(\/.*)?$/,
  /^(\/v\d+\.\d+)?\/dialog\/oauth(\/.*)?$/,
  /^\/privacy\/consent\/.+$/, // the newer "allow this app" page
  /^\/business\/loginpage$/,
];

const PAGES = {
  "linkedin.com": LINKEDIN,
  "instagram.com": INSTAGRAM,
  "api.instagram.com": [/^\/oauth\/authorize$/],
  "facebook.com": FACEBOOK,
  "web.facebook.com": FACEBOOK,
  "business.facebook.com": FACEBOOK,
};

export function isSignInPage(url) {
  const pages = PAGES[hostFromUrl(url)?.replace(/^(www|m)\./, "")];
  if (!pages) return false;
  const path = `/${new URL(url).pathname.toLowerCase().split("/").filter(Boolean).join("/")}`;
  return pages.some((page) => page.test(path));
}
