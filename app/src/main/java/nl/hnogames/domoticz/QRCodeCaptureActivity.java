
package nl.hnogames.domoticz;


import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.google.zxing.Result;

import me.dm7.barcodescanner.zxing.ZXingScannerView;
import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.utils.InsetsUtil;
import nl.hnogames.domoticz.utils.UsefulBits;


public class QRCodeCaptureActivity extends AppCompatAssistActivity implements ZXingScannerView.ResultHandler {
    private ZXingScannerView mScannerView;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!PermissionGate.isUsable(this, Feature.QR_SCAN)) {
            // The camera permission is requested by the caller, never open a scanner without it
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        mScannerView = new ZXingScannerView(this);   // Programmatically initialize the scanner view
        setContentView(mScannerView);                // Set the scanner view as the content view
        // Full screen camera: hide the bars, a swipe from the edge shows them transiently
        InsetsUtil.hideSystemBars(getWindow(), mScannerView);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mScannerView == null)
            return;
        mScannerView.setResultHandler(this); // Register ourselves as a handler for scan results.
        mScannerView.startCamera();          // Start camera on resume
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mScannerView == null)
            return;
        mScannerView.stopCamera();           // Stop camera on pause
    }

    @Override
    public void handleResult(Result rawResult) {
        // Do something with the result here
        Log.v("SCANNER", rawResult.getText()); // Prints scan results
        Log.v("SCANNER", rawResult.getBarcodeFormat().toString()); // Prints the scan format (qrcode, pdf417 etc.)
        finishWithResult(UsefulBits.ByteArrayToHexString(rawResult.getText().getBytes()));
    }

    private void finishWithResult(String QRCode) {
        Bundle conData = new Bundle();
        conData.putString("QRCODE", QRCode);
        Intent intent = new Intent();
        intent.putExtras(conData);
        setResult(RESULT_OK, intent);
        finish();
    }
}