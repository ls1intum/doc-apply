/**
 * Hands the result of the silent Keycloak sign-in check to the page that opened this frame.
 */
parent.postMessage(location.href, location.origin);
