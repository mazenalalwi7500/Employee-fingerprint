awk '
/val loggedInEmpCode/ {
    print $0
    print ""
    print "    val permissionLauncher = rememberLauncherForActivityResult("
    print "        ActivityResultContracts.RequestMultiplePermissions()"
    print "    ) { permissions ->"
    print "        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {"
    print "            viewModel.fetchRealLocation()"
    print "        }"
    print "    }"
    print ""
    print "    LaunchedEffect(Unit) {"
    print "        permissionLauncher.launch("
    print "            arrayOf("
    print "                Manifest.permission.ACCESS_FINE_LOCATION,"
    print "                Manifest.permission.ACCESS_COARSE_LOCATION"
    print "            )"
    print "        )"
    print "    }"
    print ""
    next
}
{ print $0 }
' app/src/main/java/com/example/ui/screens/EmployeeAppScreen.kt > temp.kt
mv temp.kt app/src/main/java/com/example/ui/screens/EmployeeAppScreen.kt
