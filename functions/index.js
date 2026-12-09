/**
 * Cloud Function Murmure — envoie une notification push (FCM) à l'appelé dès qu'un
 * appel est créé dans Firestore, pour réveiller son téléphone même app fermée.
 *
 * Déclencheur : création d'un document dans la collection "calls".
 */
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

exports.onCallCreated = onDocumentCreated("calls/{callId}", async (event) => {
  const call = event.data?.data();
  if (!call) return;

  const calleeUid = call.callee;
  const callerPseudo = call.callerPseudo || "Quelqu'un";
  if (!calleeUid) return;

  // Récupère le jeton FCM de l'appelé.
  const userSnap = await getFirestore().collection("users").doc(calleeUid).get();
  const token = userSnap.get("fcmToken");
  if (!token) {
    console.log("Pas de jeton FCM pour", calleeUid);
    return;
  }

  // Message "data" (haute priorité) : réveille l'app, qui affiche l'appel entrant.
  const message = {
    token,
    data: {
      type: "incoming_call",
      callId: event.params.callId,
      caller: call.caller || "",
      callerPseudo,
    },
    android: {
      priority: "high",
    },
  };

  try {
    await getMessaging().send(message);
    console.log("Push envoyé à", calleeUid);
  } catch (e) {
    console.error("Échec de l'envoi FCM :", e);
  }
});
