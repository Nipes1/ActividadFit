package com.example.actividadfit;

import android.Manifest;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1;
    private static final float MIN_DISTANCE_METERS = 20;

    private EditText editTextName;
    private Button buttonStart;
    private Button buttonStop;
    private TextView textViewStatus;

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private Location startLocation;
    private Location endLocation;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private String currentActivity = "Quieto";

    private FirebaseFirestore db;

    private boolean isRecording = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        editTextName = findViewById(R.id.editTextName);
        buttonStart = findViewById(R.id.buttonStart);
        buttonStop = findViewById(R.id.buttonStop);
        textViewStatus = findViewById(R.id.textViewStatus);

        db = FirebaseFirestore.getInstance();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer == null) {
            Toast.makeText(this, "Acelerómetro no disponible", Toast.LENGTH_SHORT).show();
        }

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                for (Location location : locationResult.getLocations()) {
                    if (isRecording) {
                        if (startLocation == null) {
                            startLocation = location;
                        }
                        endLocation = location;
                    }
                }
            }
        };

        buttonStart.setOnClickListener(v -> startRecording());
        buttonStop.setOnClickListener(v -> stopRecording());

        // Estado visual inicial
        buttonStop.setEnabled(false);
        buttonStop.setAlpha(0.5f);
    }

    private void startRecording() {
        String userName = editTextName.getText().toString();
        if (userName.isEmpty()) {
            Toast.makeText(this, "El nombre de usuario es obligatorio", Toast.LENGTH_SHORT).show();
            return;
        }

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
            return;
        }

        isRecording = true;
        startLocation = null;
        endLocation = null;

        // Actualizar estado visual y funcional
        buttonStart.setEnabled(false);
        buttonStart.setAlpha(0.5f);
        buttonStop.setEnabled(true);
        buttonStop.setAlpha(1.0f);
        editTextName.setEnabled(false);

        textViewStatus.setText("Estado: Registro iniciado");
        Toast.makeText(this, "Iniciando registro...", Toast.LENGTH_SHORT).show();

        LocationRequest locationRequest = LocationRequest.create();
        locationRequest.setPriority(LocationRequest.PRIORITY_HIGH_ACCURACY);
        locationRequest.setInterval(5000); // 5 segundos

        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper());
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    private void stopRecording() {
        if (!isRecording) return;

        isRecording = false;
        fusedLocationClient.removeLocationUpdates(locationCallback);
        if (accelerometer != null) {
            sensorManager.unregisterListener(this);
        }

        // Actualizar estado visual y funcional
        buttonStart.setEnabled(true);
        buttonStart.setAlpha(1.0f);
        buttonStop.setEnabled(false);
        buttonStop.setAlpha(0.5f);
        editTextName.setEnabled(true);

        if (startLocation != null && endLocation != null) {
            float distance = startLocation.distanceTo(endLocation);

            if (distance < MIN_DISTANCE_METERS) {
                textViewStatus.setText("Estado: Registro detenido. Distancia muy corta.");
                Toast.makeText(this, "Registro no guardado. Distancia recorrida menor a " + MIN_DISTANCE_METERS + " metros.", Toast.LENGTH_LONG).show();
                return;
            }

            saveDataToFirebase(distance);
        } else {
            textViewStatus.setText("Estado: Registro detenido. No se pudo calcular la distancia.");
            Toast.makeText(this, "No se pudo obtener la ubicación para calcular la distancia.", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveDataToFirebase(float distance) {
        String userName = editTextName.getText().toString();

        Map<String, Object> data = new HashMap<>();
        data.put("usuario", userName);
        data.put("actividadDetectada", currentActivity);
        data.put("latInicio", startLocation.getLatitude());
        data.put("lonInicio", startLocation.getLongitude());
        data.put("latFin", endLocation.getLatitude());
        data.put("lonFin", endLocation.getLongitude());
        data.put("distanciaAprox", distance);
        data.put("timestamp", System.currentTimeMillis());

        db.collection("registros_actividad")
                .add(data)
                .addOnSuccessListener(documentReference -> {
                    textViewStatus.setText("Estado: Registro guardado en Firebase.");
                    Toast.makeText(MainActivity.this, "Actividad guardada con éxito", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    textViewStatus.setText("Estado: Error al guardar.");
                    Toast.makeText(MainActivity.this, "Error al guardar la actividad", Toast.LENGTH_SHORT).show();
                });
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];

        double acceleration = Math.sqrt(x * x + y * y + z * z);

        if (acceleration > 15) {
            currentActivity = "Corriendo";
        } else if (acceleration > 11) {
            currentActivity = "Caminando";
        } else if (acceleration > 10) {
            currentActivity = "Bicicleta";
        } else {
            currentActivity = "Quieto";
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording();
            } else {
                Toast.makeText(this, "Permiso de ubicación denegado", Toast.LENGTH_SHORT).show();
            }
        }
    }
}