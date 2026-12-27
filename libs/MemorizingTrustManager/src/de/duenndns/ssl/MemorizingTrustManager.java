/* MemorizingTrustManager - a TrustManager which asks the user about invalid
 *  certificates and memorizes their decision.
 *
 * Copyright (c) 2010 Georg Lukas <georg@op-co.de>
 *
 * MemorizingTrustManager.java contains the actual trust manager and interface
 * code to create a MemorizingActivity and obtain the results.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package de.duenndns.ssl;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import androidx.core.app.NotificationCompat;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * A X509 trust manager implementation which asks the user about invalid
 * certificates and memorizes their decision.
 * <p>
 * The certificate validity is checked using the system default X509
 * TrustManager, creating a query Dialog if the check fails.
 * <p>
 * <b>WARNING:</b> This only works if a dedicated thread is used for
 * opening sockets!
 */
public class MemorizingTrustManager implements X509TrustManager {
	final static String DECISION_INTENT = "de.duenndns.ssl.DECISION";
	final static String DECISION_INTENT_ID     = DECISION_INTENT + ".decisionId";
	final static String DECISION_INTENT_CERT   = DECISION_INTENT + ".cert";
	final static String DECISION_INTENT_CHOICE = DECISION_INTENT + ".decisionChoice";

	private final static Logger LOGGER = Logger.getLogger(MemorizingTrustManager.class.getName());
	final static String DECISION_TITLE_ID      = DECISION_INTENT + ".titleId";
	private final static int NOTIFICATION_ID = 100509;
	/** A question left open longer than this counts as "no", for that connection only. */
	private final static long ANSWER_WITHIN_MS = 3 * 60 * 1000L;

	final static String NO_TRUST_ANCHOR = "Trust anchor for certification path not found.";
	
	static String KEYSTORE_DIR = "KeyStore";
	static String KEYSTORE_FILE = "KeyStore.bks";

	Context master;
	Activity foregroundAct;
	private volatile Foreground foreground;
	NotificationManager notificationManager;
	private static final SecureRandom IDS = new SecureRandom();
	static final Map<Integer, MTMDecision> openDecisions = new HashMap<>();

	/** Runs on the main thread. */
	Executor mainThread;
	private File keyStoreFile;
	private KeyStore appKeyStore;
	/** Whether the keystore file was read, and whether there is one which could not be read. */
	private boolean keyStoreLoaded;
	private boolean keyStoreUnreadable;
	private X509TrustManager defaultTrustManager;
	X509TrustManager appTrustManager;
	long answerWithinMs = ANSWER_WITHIN_MS;

	/** Creates an instance of the MemorizingTrustManager class that falls back to a custom TrustManager.
	 *
	 * You need to supply the application context. This has to be one of:
	 *    - Application
	 *    - Activity
	 *    - Service
	 *
	 * The context is used for file management, to display the dialog /
	 * notification and for obtaining translated strings.
	 *
	 * @param m Context for the application.
	 * @param defaultTrustManager Delegate trust management to this TM. If null, the user must accept every certificate.
	 */
	public MemorizingTrustManager(Context m, X509TrustManager defaultTrustManager) {
		init(m);
		this.appTrustManager = getTrustManager(appKeyStore);
		this.defaultTrustManager = defaultTrustManager;
	}

	/** Creates an instance of the MemorizingTrustManager class using the system X509TrustManager.
	 *
	 * You need to supply the application context. This has to be one of:
	 *    - Application
	 *    - Activity
	 *    - Service
	 *
	 * The context is used for file management, to display the dialog /
	 * notification and for obtaining translated strings.
	 *
	 * @param m Context for the application.
	 */
	public MemorizingTrustManager(Context m) {
		init(m);
		this.appTrustManager = getTrustManager(appKeyStore);
		this.defaultTrustManager = getTrustManager(null);
	}

	void init(Context m) {
		master = m;
		Handler handler = new Handler(m.getMainLooper());
		mainThread = handler::post;
		notificationManager = (NotificationManager)master.getSystemService(Context.NOTIFICATION_SERVICE);

		Application app;
		if (m instanceof Application) {
			app = (Application)m;
		} else if (m instanceof Service) {
			app = ((Service)m).getApplication();
		} else if (m instanceof Activity) {
			app = ((Activity)m).getApplication();
		} else throw new ClassCastException("MemorizingTrustManager context must be either Activity or Service!");

		File dir = app.getDir(KEYSTORE_DIR, Context.MODE_PRIVATE);
		keyStoreFile = new File(dir + File.separator + KEYSTORE_FILE);

		appKeyStore = loadAppKeyStore();
		noteEarlierServerOwn();
	}

	
	/**
	 * Returns a X509TrustManager list containing a new instance of
	 * TrustManagerFactory.
	 *
	 * This function is meant for convenience only. You can use it
	 * as follows to integrate TrustManagerFactory for HTTPS sockets:
	 *
	 * <pre>
	 *     SSLContext sc = SSLContext.getInstance("TLS");
	 *     sc.init(null, MemorizingTrustManager.getInstanceList(this),
	 *         new java.security.SecureRandom());
	 *     HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());
	 * </pre>
	 * @param c Activity or Service to show the Dialog / Notification
	 */
	public static X509TrustManager[] getInstanceList(Context c) {
		return new X509TrustManager[] { new MemorizingTrustManager(c) };
	}

	/**
	 * Binds an Activity to the MTM for displaying the query dialog.
	 *
	 * This is useful if your connection is run from a service that is
	 * triggered by user interaction -- in such cases the activity is
	 * visible and the user tends to ignore the service notification.
	 *
	 * You should never have a hidden activity bound to MTM! Use this
	 * function in onResume() and @see unbindDisplayActivity in onPause().
	 *
	 * @param act Activity to be bound
	 */
	public void bindDisplayActivity(Activity act) {
		foregroundAct = act;
	}

	/**
	 * Removes an Activity from the MTM display stack.
	 *
	 * Always call this function when the Activity added with
	 * {@link #bindDisplayActivity(Activity)} is hidden.
	 *
	 * @param act Activity to be unbound
	 */
	public void unbindDisplayActivity(Activity act) {
		// do not remove if it was overridden by a different activity
		if (foregroundAct == act)
			foregroundAct = null;
	}

	/**
	 * Tells the MTM whether the app is on screen. While it is not, nobody is asked and what would be asked about is
	 * refused.
	 */
	public void setForeground(Foreground foreground) {
		this.foreground = foreground;
	}

	/**
	 * Changes the path for the KeyStore file.
	 *
	 * The actual filename relative to the app's directory will be
	 * <code>app_<i>dirname</i>/<i>filename</i></code>.
	 *
	 * @param dirname directory to store the KeyStore.
	 * @param filename file name for the KeyStore.
	 */
	public static void setKeyStoreFile(String dirname, String filename) {
		KEYSTORE_DIR = dirname;
		KEYSTORE_FILE = filename;
	}

	/**
	 * Get a list of all certificate aliases stored in MTM.
	 *
	 * @return an {@link Enumeration} of all certificates
	 */
	public Enumeration<String> getCertificates() {
		try {
			List<String> aliases = new ArrayList<>();
			for (String alias : Collections.list(appKeyStore.aliases())) {
				if (!AcceptedCertificates.isServerOwnAlias(alias)) aliases.add(alias);
			}
			return Collections.enumeration(aliases);
		} catch (KeyStoreException e) {
			// this should never happen, however...
			throw new RuntimeException(e);
		}
	}

	/**
	 * Get a certificate for a given alias.
	 *
	 * @param alias the certificate's alias as returned by {@link #getCertificates()}.
	 *
	 * @return the certificate associated with the alias or <tt>null</tt> if none found.
	 */
	public Certificate getCertificate(String alias) {
		try {
			return appKeyStore.getCertificate(alias);
		} catch (KeyStoreException e) {
			// this should never happen, however...
			throw new RuntimeException(e);
		}
	}

	/**
	 * Removes the given certificate from MTMs key store.
	 *
	 * <p>
	 * <b>WARNING</b>: this does not immediately invalidate the certificate. It is
	 * well possible that (a) data is transmitted over still existing connections or
	 * (b) new connections are created using TLS renegotiation, without a new cert
	 * check.
	 * </p>
	 * @param alias the certificate's alias as returned by {@link #getCertificates()}.
	 *
	 * @throws KeyStoreException if the certificate could not be deleted.
	 */
	public void deleteCertificate(String alias) throws KeyStoreException {
		synchronized (appKeyStore) {
			// the note goes with its certificate, never by itself
			if (AcceptedCertificates.isServerOwnAlias(alias)) return;
			appKeyStore.deleteEntry(alias);
			dropStaleNotes();
			keyStoreUpdated();
		}
	}

	/**
	 * Creates a new hostname verifier supporting user interaction.
	 *
	 * <p>This method creates a new {@link HostnameVerifier} that is bound to
	 * the given instance of {@link MemorizingTrustManager}, and leverages an
	 * existing {@link HostnameVerifier}. The returned verifier performs the
	 * following steps, returning as soon as one of them succeeds:
	 *  </p>
	 *  <ol>
	 *  <li>Success, if the wrapped defaultVerifier accepts the certificate.</li>
	 *  <li>Success, if the server certificate is stored in the keystore under the given hostname.</li>
	 *  <li>Ask the user and return accordingly.</li>
	 *  <li>Failure on exception.</li>
	 *  </ol>
	 *
	 * @param defaultVerifier the {@link HostnameVerifier} that should perform the actual check
	 * @return a new hostname verifier using the MTM's key store
	 *
	 * @throws IllegalArgumentException if the defaultVerifier parameter is null
	 */
	public HostnameVerifier wrapHostnameVerifier(final HostnameVerifier defaultVerifier) {
		if (defaultVerifier == null)
			throw new IllegalArgumentException("The default verifier may not be null");
		
		return new MemorizingHostnameVerifier(defaultVerifier);
	}
	
	X509TrustManager getTrustManager(KeyStore ks) {
		try {
			TrustManagerFactory tmf = TrustManagerFactory.getInstance("X509");
			tmf.init(ks);
			for (TrustManager t : tmf.getTrustManagers()) {
				if (t instanceof X509TrustManager) {
					return (X509TrustManager)t;
				}
			}
		} catch (Exception e) {
			// Here, we are covering up errors. It might be more useful
			// however to throw them out of the constructor so the
			// embedding app knows something went wrong.
			LOGGER.log(Level.SEVERE, "getTrustManager(" + ks + ")", e);
		}
		return null;
	}

	KeyStore loadAppKeyStore() {
		KeyStore ks;
		try {
			ks = KeyStore.getInstance(KeyStore.getDefaultType());
		} catch (KeyStoreException e) {
			LOGGER.log(Level.SEVERE, "getAppKeyStore()", e);
			return null;
		}
		keyStoreLoaded = false;
		try {
			ks.load(null, null);
			try (java.io.FileInputStream in = new java.io.FileInputStream(keyStoreFile)) {
				ks.load(in, "MTM".toCharArray());
				keyStoreLoaded = true;
			}
		} catch (java.io.FileNotFoundException e) {
			LOGGER.log(Level.INFO, "getAppKeyStore(" + keyStoreFile + ") - file does not exist");
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "getAppKeyStore(" + keyStoreFile + ")", e);
			try {
				// nothing which was half read is kept
				ks.load(null, null);
			} catch (Exception again) {
				LOGGER.log(Level.SEVERE, "getAppKeyStore()", again);
			}
		}
		keyStoreUnreadable = !keyStoreLoaded && keyStoreFile.exists();
		return ks;
	}

	void storeCert(String alias, Certificate cert) {
		synchronized (appKeyStore) {
			try {
				appKeyStore.setCertificateEntry(alias, cert);
				dropStaleNotes();
			} catch (KeyStoreException e) {
				LOGGER.log(Level.SEVERE, "storeCert(" + cert + ")", e);
				return;
			}
			keyStoreUpdated();
		}
	}

	/**
	 * Stores a certificate which was accepted as a server's own. A self-signed one is noted as such, by a second entry
	 * in the keystore: it then signs for no other, see {@link AcceptedCertificates}.
	 */
	void storeServerCert(String alias, X509Certificate cert) {
		synchronized (appKeyStore) {
			try {
				// the note first: the certificate is never stored without it
				if (AcceptedCertificates.isSelfSigned(cert)) noteServerOwn(cert);
			} catch (KeyStoreException e) {
				LOGGER.log(Level.SEVERE, "storeServerCert", e);
				return;
			}
			storeCert(alias, cert);
		}
	}

	private void noteServerOwn(X509Certificate cert) throws KeyStoreException {
		appKeyStore.setCertificateEntry(AcceptedCertificates.serverOwnAlias(cert), cert);
	}

	/** Removes the notes of certificates which are no longer kept: they would stay trust anchors. */
	private void dropStaleNotes() throws KeyStoreException {
		Set<Certificate> kept = new HashSet<>();
		List<String> notes = new ArrayList<>();
		for (String alias : Collections.list(appKeyStore.aliases())) {
			if (AcceptedCertificates.isServerOwnAlias(alias)) notes.add(alias);
			else kept.add(appKeyStore.getCertificate(alias));
		}
		for (String note : notes) {
			if (!kept.contains(appKeyStore.getCertificate(note))) appKeyStore.deleteEntry(note);
		}
	}

	/**
	 * Notes what was stored before the notes were entries of the keystore: the certificates named in the ".own" file of
	 * that time, which is deleted once they are saved, and every self-signed one with subject alternative names, which
	 * is what a server's own certificate has and a private authority usually has not. That file could be lost or cut
	 * short, so it is not the only source.
	 */
	private void noteEarlierServerOwn() {
		// without the certificates nothing can be taken over, and the file has to stay
		if (appKeyStore == null || !keyStoreLoaded) return;
		File file = new File(keyStoreFile.getPath() + ".own");
		Set<String> named = new HashSet<>();
		boolean read = false;
		try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
			for (String line = reader.readLine(); line != null; line = reader.readLine())
				named.add(line.trim());
			read = true;
		} catch (FileNotFoundException e) {
			// nothing to take over
		} catch (IOException e) {
			LOGGER.log(Level.SEVERE, "noteEarlierServerOwn", e);
		}
		synchronized (appKeyStore) {
			boolean changed = false;
			try {
				for (String alias : Collections.list(appKeyStore.aliases())) {
					Certificate kept = appKeyStore.getCertificate(alias);
					if (AcceptedCertificates.isServerOwnAlias(alias) || !(kept instanceof X509Certificate)) continue;
					X509Certificate cert = (X509Certificate) kept;
					if (!AcceptedCertificates.isSelfSigned(cert)
							|| appKeyStore.containsAlias(AcceptedCertificates.serverOwnAlias(cert)))
						continue;
					if (named.contains(AcceptedCertificates.fingerprint(cert))
							|| cert.getExtensionValue("2.5.29.17") != null) {
						noteServerOwn(cert);
						changed = true;
					}
				}
			} catch (KeyStoreException e) {
				LOGGER.log(Level.SEVERE, "noteEarlierServerOwn", e);
				return;
			}
			if ((!changed || keyStoreUpdated()) && read && !file.delete())
				LOGGER.log(Level.WARNING, "noteEarlierServerOwn: the earlier file stays");
		}
	}

	/** Saves the keystore, as a whole or not at all. False when it could not be saved. */
	boolean keyStoreUpdated() {
		// reload appTrustManager
		appTrustManager = getTrustManager(appKeyStore);

		// written beside the old file and moved over it: a half written one would lose what was accepted
		File next = new File(keyStoreFile.getPath() + ".tmp");
		try {
			try (java.io.FileOutputStream out = new java.io.FileOutputStream(next)) {
				appKeyStore.store(out, "MTM".toCharArray());
				out.getFD().sync();
			}
			if (keyStoreUnreadable) {
				// it may hold what was accepted: kept beside the new one rather than replaced by it
				if (!moveAside()) {
					next.delete();
					return false;
				}
				keyStoreUnreadable = false;
			}
			if (next.renameTo(keyStoreFile)) return true;
			LOGGER.log(Level.SEVERE, "storeCert(" + keyStoreFile + "): not replaced");
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "storeCert(" + keyStoreFile + ")", e);
		}
		next.delete();
		return false;
	}

	private boolean moveAside() {
		if (!keyStoreFile.exists()) return true;
		String path = keyStoreFile.getPath() + ".unreadable";
		File aside = new File(path);
		for (int i = 1; aside.exists(); i++) aside = new File(path + "." + i);
		if (keyStoreFile.renameTo(aside)) {
			// the notes of an earlier version belong to that keystore
			File own = new File(keyStoreFile.getPath() + ".own");
			if (own.exists() && !own.renameTo(new File(aside.getPath() + ".own")))
				LOGGER.log(Level.SEVERE, "storeCert(" + own + "): not moved");
			return true;
		}
		LOGGER.log(Level.SEVERE, "storeCert(" + keyStoreFile + "): unreadable and not moved");
		return false;
	}

	private boolean isExpiredException(Throwable e) {
		do {
			if (e instanceof CertificateExpiredException)
				return true;
			e = e.getCause();
		} while (e != null);
		return false;
	}

	public void checkCertTrusted(X509Certificate[] chain, String authType, boolean isServer, boolean interactive)
		throws CertificateException
	{
		LOGGER.log(Level.FINE, "checkCertTrusted(" + chain + ", " + authType + ", " + isServer + ")");
		try {
			LOGGER.log(Level.FINE, "checkCertTrusted: trying appTrustManager");
			if (isServer)
				appTrustManager.checkServerTrusted(chain, authType);
			else
				appTrustManager.checkClientTrusted(chain, authType);
			// an accepted certificate which may not sign others passes for itself only
			if (!AcceptedCertificates.vouchesFor(chain, appKeyStore))
				throw new CertificateException("Signed by an accepted certificate which is no authority");
		} catch (CertificateException ae) {
			LOGGER.log(Level.FINER, "checkCertTrusted: appTrustManager failed", ae);
			// expiredness is only ignored for what the user accepted
			if (AcceptedCertificates.trustsDespite(chain, appKeyStore, isExpiredException(ae))) {
				LOGGER.log(Level.INFO, "checkCertTrusted: accepting certificate accepted before");
				return;
			}
			try {
				if (defaultTrustManager == null)
					throw ae;
				LOGGER.log(Level.FINE, "checkCertTrusted: trying defaultTrustManager");
				if (isServer)
					defaultTrustManager.checkServerTrusted(chain, authType);
				else
					defaultTrustManager.checkClientTrusted(chain, authType);
			} catch (CertificateException e) {
				e.printStackTrace();
				if (interactive) {
					interactCert(chain, authType, e);
				} else {
					throw e;
				}
			}
		}
	}

	public void checkClientTrusted(X509Certificate[] chain, String authType)
		throws CertificateException
	{
		checkCertTrusted(chain, authType, false,true);
	}

	public void checkServerTrusted(X509Certificate[] chain, String authType)
		throws CertificateException
	{
		checkCertTrusted(chain, authType, true, true);
	}

	public X509Certificate[] getAcceptedIssuers()
	{
		LOGGER.log(Level.FINE, "getAcceptedIssuers()");
		return defaultTrustManager.getAcceptedIssuers();
	}

	/** Not to be guessed and not counted from zero: an id of an earlier process must not answer a new question. */
	static int createDecisionId(MTMDecision d) {
		synchronized(openDecisions) {
			int myId;
			do {
				myId = IDS.nextInt();
			} while (myId == MTMDecision.DECISION_INVALID || openDecisions.containsKey(myId));
			openDecisions.put(myId, d);
			return myId;
		}
	}

	/**
	 * For the dialog of a question: [ended] runs on the main thread if the question ends without an answer. False when
	 * it has ended already.
	 */
	static boolean whileOpen(int decisionId, Runnable ended) {
		synchronized(openDecisions) {
			MTMDecision d = openDecisions.get(decisionId);
			if (d == null)
				return false;
			d.ended = ended;
			return true;
		}
	}

	private static String hexString(byte[] data) {
		StringBuffer si = new StringBuffer();
		for (int i = 0; i < data.length; i++) {
			si.append(String.format("%02x", data[i]));
			if (i < data.length - 1)
				si.append(":");
		}
		return si.toString();
	}

	private static String certHash(final X509Certificate cert, String digest) {
		try {
			MessageDigest md = MessageDigest.getInstance(digest);
			md.update(cert.getEncoded());
			return hexString(md.digest());
		} catch (java.security.cert.CertificateEncodingException e) {
			return e.getMessage();
		} catch (java.security.NoSuchAlgorithmException e) {
			return e.getMessage();
		}
	}

	private void certDetails(StringBuffer si, X509Certificate c) {
		SimpleDateFormat validityDateFormater = new SimpleDateFormat("yyyy-MM-dd");
		si.append("\n");
		si.append(c.getSubjectDN().toString());
		si.append("\n");
		si.append(validityDateFormater.format(c.getNotBefore()));
		si.append(" - ");
		si.append(validityDateFormater.format(c.getNotAfter()));
		si.append("\nSHA-256: ");
		si.append(certHash(c, "SHA-256"));
		si.append("\nSHA-1: ");
		si.append(certHash(c, "SHA-1"));
		si.append("\nSigned by: ");
		si.append(c.getIssuerDN().toString());
		si.append("\n");
	}
	
	private String certChainMessage(final X509Certificate[] chain, CertificateException cause) {
		Throwable e = cause;
		LOGGER.log(Level.FINE, "certChainMessage for " + e);
		StringBuffer si = new StringBuffer();
		if (e.getCause() != null) {
			e = e.getCause();
			// HACK: there is no sane way to check if the error is a "trust anchor
			// not found", so we use string comparison.
			if (NO_TRUST_ANCHOR.equals(e.getMessage())) {
				si.append(master.getString(R.string.mtm_trust_anchor));
			} else
				si.append(e.getLocalizedMessage());
			si.append("\n");
		}
		si.append("\n");
		si.append(master.getString(R.string.mtm_connect_anyway));
		si.append("\n\n");
		si.append(master.getString(R.string.mtm_cert_details));
		for (X509Certificate c : chain) {
			certDetails(si, c);
		}
		return si.toString();
	}

	private String hostNameMessage(X509Certificate cert, String hostname) {
		StringBuffer si = new StringBuffer();

		si.append(master.getString(R.string.mtm_hostname_mismatch, hostname));
		si.append("\n\n");
		try {
			Collection<List<?>> sans = cert.getSubjectAlternativeNames();
			if (sans == null) {
				si.append(cert.getSubjectDN());
				si.append("\n");
			} else for (List<?> altName : sans) {
				Object name = altName.get(1);
				if (name instanceof String) {
					si.append("[");
					si.append((Integer)altName.get(0));
					si.append("] ");
					si.append(name);
					si.append("\n");
				}
			}
		} catch (CertificateParsingException e) {
			e.printStackTrace();
			si.append("<Parsing error: ");
			si.append(e.getLocalizedMessage());
			si.append(">\n");
		}
		si.append("\n");
		si.append(master.getString(R.string.mtm_connect_anyway));
		si.append("\n\n");
		si.append(master.getString(R.string.mtm_cert_details));
		certDetails(si, cert);
		return si.toString();
	}

	void startActivityNotification(Intent intent, int decisionId, String certName) {
		PendingIntent call = PendingIntent.getActivity(master, 0, intent, PendingIntent.FLAG_IMMUTABLE);
		NotificationCompat.Builder builder = new NotificationCompat.Builder(getUI());
		builder.setSmallIcon(android.R.drawable.ic_lock_lock)
				.setContentTitle(master.getString(R.string.mtm_notification))
				.setContentText(certName)
				.setAutoCancel(true).setWhen(System.currentTimeMillis())
				.setDefaults(Notification.DEFAULT_LIGHTS | Notification.DEFAULT_VIBRATE | Notification.DEFAULT_SOUND)
				.setContentIntent(call);
		notificationManager.notify(NOTIFICATION_ID + decisionId, builder.build());
	}

	/**
	 * Returns the top-most entry of the activity stack.
	 *
	 * @return the Context of the currently bound UI or the master context if none is bound
	 */
	Context getUI() {
		return (foregroundAct != null) ? foregroundAct : master;
	}

	int interact(final String message, final int titleId) {
		/* prepare the MTMDecision blocker object */
		MTMDecision choice = new MTMDecision();
		final int myId = createDecisionId(choice);

		mainThread.execute(new Runnable() {
			public void run() {
				synchronized(openDecisions) {
					// nobody waits for the answer any more
					if (!openDecisions.containsKey(myId))
						return;
				}
				// looked at here, after what the main thread was still busy with, such as showing an activity
				if (!Question.mayAsk(foreground)) {
					interactResult(myId, MTMDecision.DECISION_ABORT);
					return;
				}
				Intent ni = new Intent(master, MemorizingActivity.class);
				ni.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				ni.setData(Uri.parse(MemorizingTrustManager.class.getName() + "/" + myId));
				ni.putExtra(DECISION_INTENT_ID, myId);
				ni.putExtra(DECISION_INTENT_CERT, message);
				ni.putExtra(DECISION_TITLE_ID, titleId);

				// we try to directly start the activity and fall back to
				// making a notification
				try {
					getUI().startActivity(ni);
				} catch (Exception e) {
					LOGGER.log(Level.FINE, "startActivity(MemorizingActivity)", e);
					startActivityNotification(ni, myId, message);
				}
			}
		});

		LOGGER.log(Level.FINE, "waiting on " + myId);
		int state = Question.await(choice, answerWithinMs);
		final boolean unanswered;
		final Runnable ended;
		synchronized(openDecisions) {
			// an answer takes the question out before it wakes this thread
			unanswered = openDecisions.remove(myId) != null;
			ended = choice.ended;
		}
		if (unanswered) {
			mainThread.execute(new Runnable() {
				public void run() {
					if (notificationManager != null)
						notificationManager.cancel(NOTIFICATION_ID + myId);
					if (ended != null)
						ended.run();
				}
			});
		}
		LOGGER.log(Level.FINE, "finished wait on " + myId + ": " + state);
		return state;
	}
	
	void interactCert(final X509Certificate[] chain, String authType, CertificateException cause)
			throws CertificateException
	{
		switch (interact(certChainMessage(chain, cause), R.string.mtm_accept_cert)) {
		case MTMDecision.DECISION_ALWAYS:
			storeServerCert(chain[0].getSubjectDN().toString(), chain[0]); // only the server cert, not the whole chain
		case MTMDecision.DECISION_ONCE:
			break;
		default:
			throw (cause);
		}
	}

	boolean interactHostname(X509Certificate cert, String hostname)
	{
		switch (interact(hostNameMessage(cert, hostname), R.string.mtm_accept_servername)) {
		case MTMDecision.DECISION_ALWAYS:
			storeServerCert(hostname, cert);
		case MTMDecision.DECISION_ONCE:
			return true;
		default:
			return false;
		}
	}

	protected static void interactResult(int decisionId, int choice) {
		MTMDecision d;
		synchronized(openDecisions) {
			 d = openDecisions.remove(decisionId);
		}
		if (d == null) {
			LOGGER.log(Level.SEVERE, "interactResult: aborting due to stale decision reference!");
			return;
		}
		synchronized(d) {
			d.state = choice;
			d.notify();
		}
	}
	
	class MemorizingHostnameVerifier implements HostnameVerifier {
		private HostnameVerifier defaultVerifier;
		
		public MemorizingHostnameVerifier(HostnameVerifier wrapped) {
			defaultVerifier = wrapped;
		}

		protected boolean verify(String hostname, SSLSession session, boolean interactive) {
			LOGGER.log(Level.FINE, "hostname verifier for " + hostname + ", trying default verifier first");
			// if the default verifier accepts the hostname, we are done
			if (defaultVerifier.verify(hostname, session)) {
				LOGGER.log(Level.FINE, "default verifier accepted " + hostname);
				return true;
			}
			// otherwise, we check if the hostname is an alias for this cert in our keystore
			try {
				X509Certificate cert = (X509Certificate)session.getPeerCertificates()[0];
				//Log.d(TAG, "cert: " + cert);
				if (cert.equals(appKeyStore.getCertificate(hostname.toLowerCase(Locale.US)))) {
					LOGGER.log(Level.FINE, "certificate for " + hostname + " is in our keystore. accepting.");
					return true;
				} else {
					LOGGER.log(Level.FINE, "server " + hostname + " provided wrong certificate, asking user.");
					if (interactive) {
						return interactHostname(cert, hostname);
					} else {
						return false;
					}
				}
			} catch (Exception e) {
				e.printStackTrace();
				return false;
			}
		}
		
		@Override
		public boolean verify(String hostname, SSLSession session) {
			return verify(hostname, session, true);
		}
	}
	
	public X509TrustManager getNonInteractive() {
		return new NonInteractiveMemorizingTrustManager();
	}
	
	private class NonInteractiveMemorizingTrustManager implements X509TrustManager {

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String authType)
				throws CertificateException {
			MemorizingTrustManager.this.checkCertTrusted(chain, authType, false, false);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String authType)
				throws CertificateException {
			MemorizingTrustManager.this.checkCertTrusted(chain, authType, true, false);
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return MemorizingTrustManager.this.getAcceptedIssuers();
		}
		
	}
}
