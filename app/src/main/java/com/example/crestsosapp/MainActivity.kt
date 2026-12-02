package com.example.crestsosapp

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.*
import android.telephony.SmsManager
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.crestsosapp.databinding.ActivityMainBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.*

@SuppressLint("MissingPermission") // Permissions are handled by our requestAllPermissions function
class MainActivity : AppCompatActivity() {

    // --- View Binding ---
    private lateinit var binding: ActivityMainBinding

    // --- Bluetooth ---
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanning = false
    private val handler = Handler(Looper.getMainLooper())
    private val SCAN_PERIOD: Long = 10000

    private lateinit var deviceListAdapter: DeviceListAdapter
    private var bluetoothGatt: BluetoothGatt? = null

    // --- Location ---
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    companion object {
        const val REQUEST_ALL_PERMISSIONS = 100
        // NOTE: ACCESS_FINE_LOCATION is required for BLE scanning on older versions anyway
        val REQUIRED_PERMISSIONS_PRE12 = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.SEND_SMS
        )
        val REQUIRED_PERMISSIONS_12_PLUS = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.SEND_SMS
        )

        val SOS_CHARACTERISTIC_UUID: UUID =
            UUID.fromString("0000fea1-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val SOS_TRIGGER = "07-00-00-00-00-00-00-00-00-00"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        setupRecyclerView()
        setupClickListeners()

        requestAllPermissions()

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter
        if (bluetoothAdapter == null) {
            Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_LONG).show()
            binding.scanButton.isEnabled = false
            return
        }
        scanner = bluetoothAdapter?.bluetoothLeScanner

        // Initialize the location client
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
    }

    private fun setupRecyclerView() {
        deviceListAdapter = DeviceListAdapter { device ->
            stopScan()
            connectToDevice(device)
        }
        binding.deviceRecyclerView.apply {
            adapter = deviceListAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
        }
    }

    private fun setupClickListeners() {
        binding.scanButton.setOnClickListener {
            if (scanning) {
                stopScan()
            } else {
                startScan()
            }
        }
        binding.disconnectButton.setOnClickListener {
            bluetoothGatt?.disconnect()
        }
    }

    private fun updateUiForScanState(isScanning: Boolean) {
        scanning = isScanning
        if (isScanning) {
            binding.progressBar.visibility = View.VISIBLE
            binding.emptyView.visibility = View.GONE
            binding.scanButton.text = "Stop Scan"
            deviceListAdapter.clear()
        } else {
            binding.progressBar.visibility = View.GONE
            binding.scanButton.text = "Start Scan"
            if (deviceListAdapter.itemCount == 0) {
                binding.emptyView.visibility = View.VISIBLE
            }
        }
    }

    private fun updateUiForConnectionState(device: BluetoothDevice?, isConnected: Boolean) {
        if (isConnected && device != null) {
            val intent = Intent(this@MainActivity, ConnectedActivity::class.java).apply {
                putExtra("DEVICE_NAME", device.name ?: "Unknown Device")
                putExtra("DEVICE_ADDRESS", device.address)
            }
            startActivity(intent)
            updateUiForConnectionState(null, false)
        } else {
            binding.statusCard.visibility = View.GONE
            binding.deviceRecyclerView.visibility = View.VISIBLE
            binding.scanButton.visibility = View.VISIBLE
            if(deviceListAdapter.itemCount == 0) {
                binding.emptyView.visibility = View.VISIBLE
            }
        }
    }

    private fun startScan() {
        if (scanner == null || scanning) return
        updateUiForScanState(true)
        handler.postDelayed({ stopScan() }, SCAN_PERIOD)
        scanner?.startScan(leScanCallback)
        Log.d("BLE", "Scan started")
    }

    private fun stopScan() {
        if (!scanning) return
        handler.removeCallbacksAndMessages(null)
        updateUiForScanState(false)
        scanner?.stopScan(leScanCallback)
        Log.d("BLE", "Scan stopped")
    }

    private val leScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            result?.device?.let { device -> deviceListAdapter.addDevice(device) }
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        Log.d("BLE", "Connecting to ${device.address}")
        Toast.makeText(this, "Connecting to ${device.name ?: "Unknown"}...", Toast.LENGTH_SHORT).show()
        bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val device = gatt.device
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread { updateUiForConnectionState(device, true) }
                handler.postDelayed({
                    Log.d("BLE", "Discovering services...")
                    gatt.discoverServices()
                }, 600)
            } else {
                // In a real app, you would want a more robust way to handle disconnects,
                // perhaps with a broadcast to the ConnectedActivity.
                gatt.close()
                bluetoothGatt = null
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.d("BLE", "Services discovered")
                val characteristic = gatt.services
                    .flatMap { it.characteristics }
                    .find { it.uuid == SOS_CHARACTERISTIC_UUID }
                characteristic?.let { enableNotifications(gatt, it) }
            } else {
                Log.e("BLE", "Service discovery failed, status=$status")
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            val valueHex = value.joinToString("-") { String.format("%02X", it) }
            Log.d("BLE", "Characteristic changed: $valueHex")
            if (valueHex.equals(SOS_TRIGGER, true)) {
                // *** THIS IS THE UPDATED CALL ***
                fetchLocationAndSendSOS()
            }
        }
    }

    // --- NEW LOCATION AND SOS FUNCTIONS ---

    @SuppressLint("MissingPermission")
    private fun fetchLocationAndSendSOS() {
        // We must have permissions to get here, but a safety check is good practice.
        val permissions = REQUIRED_PERMISSIONS_12_PLUS // Use the most comprehensive list
        if (permissions.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "Permissions are required to send an SOS with location.", Toast.LENGTH_LONG).show()
            sendSOS(null) // Send SOS without location as a fallback
            return
        }

        // Request the current location with high accuracy.
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location: Location? ->
                if (location == null) {
                    Log.w("Location", "Failed to get location, but onSuccess was called.")
                    Toast.makeText(this, "Couldn't get location. Sending SOS without it.", Toast.LENGTH_LONG).show()
                    sendSOS(null)
                } else {
                    Log.i("Location", "Location found: ${location.latitude}, ${location.longitude}")
                    Toast.makeText(this, "Location found. Sending SOS.", Toast.LENGTH_SHORT).show()
                    sendSOS(location)
                }
            }
            .addOnFailureListener { e ->
                Log.e("Location", "Failed to get location: ${e.message}")
                Toast.makeText(this, "Failed to get location. Sending SOS without it.", Toast.LENGTH_LONG).show()
                sendSOS(null)
            }
    }

    private fun sendSOS(location: Location?) {
        val sosMessage = if (location != null) {
            // Create a Google Maps link for easy access
            val mapsLink = "https://maps.google.com/?q=${location.latitude},${location.longitude}"
            "SOS Triggered! My location is: $mapsLink"
        } else {
            "SOS Triggered! My location is currently unavailable."
        }

        try {
            val prefs = getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)
            val phoneNumber = prefs.getString("emergency_number", "")?.trim().orEmpty()
            if (phoneNumber.isEmpty()) {
                runOnUiThread {
                    Toast.makeText(this, "No emergency contact configured in settings.", Toast.LENGTH_LONG).show()
                }
                return
            }
            SmsManager.getDefault().sendTextMessage(phoneNumber, null, sosMessage, null, null)
            runOnUiThread {
                Toast.makeText(this, "SOS message sent to configured emergency contact!", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Log.e("SMS", "Failed to send SOS: ${e.message}")
            runOnUiThread {
                Toast.makeText(this, "Failed to send SOS.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // --- PERMISSION HANDLING ---

    private fun enableNotifications(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CCCD_UUID)
        descriptor?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                gatt.writeDescriptor(it)
            }
            Log.d("BLE", "CCCD written for notifications")
        }
    }

    private fun requestAllPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            REQUIRED_PERMISSIONS_12_PLUS
        } else {
            REQUIRED_PERMISSIONS_PRE12
        }
        val toRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (toRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, toRequest.toTypedArray(), REQUEST_ALL_PERMISSIONS)
        } else {
            binding.scanButton.isEnabled = true
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_ALL_PERMISSIONS) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                binding.scanButton.isEnabled = true
            } else {
                Toast.makeText(this, "Permissions are required to scan for devices.", Toast.LENGTH_LONG).show()
                binding.scanButton.isEnabled = false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bluetoothGatt?.close()
        bluetoothGatt = null
    }
}