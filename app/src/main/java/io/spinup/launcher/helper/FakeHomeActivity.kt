package io.spinup.launcher.helper

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import io.spinup.launcher.R

class FakeHomeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fake_home)
    }
}