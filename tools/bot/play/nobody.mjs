/**
 * No test may ask Mojang: `/op`, `/ban`, `/whitelist` and `/fetchprofile` with a new name do. So a server started here gets a
 * session service that nobody is, unless the caller names one. Every script that starts a server takes this.
 */
export const nobodyAsked = (args = []) => args.some(a => /^--(session-server|discovery-url)/.test(a)) ? {} : { BMC_SESSION_SERVER: 'http://127.0.0.1:1' }
