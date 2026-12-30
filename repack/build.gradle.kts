plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(21) }
application { mainClass = "com.monkopedia.ralkalest.repack.MainKt" }
dependencies { implementation("io.github.reandroid:ARSCLib:1.4.0"); testImplementation(kotlin("test-junit")) }
