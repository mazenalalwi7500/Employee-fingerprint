sed -i '/val currentUser by authViewModel.currentUser.collectAsState()/!b; n; /if (currentUser == null) {/!b; c\
                            if (currentUser == null) {\
                                LoginScreen(authViewModel = authViewModel, mainViewModel = mainViewModel)\
                            } else {\
                                LaunchedEffect(currentUser) {\
                                    val email = currentUser?.email\
                                    if (email != null && email.contains("@")) {\
                                        val emp = email.substringBefore("@").uppercase()\
                                        val org = email.substringAfter("@").substringBefore(".").uppercase()\
                                        mainViewModel.setOrganizationByCode(org, "الموظف $emp", emp)\
                                    }\
                                }\
                                EmployeeAppScreen(viewModel = mainViewModel, authViewModel = authViewModel)\
                            }
' app/src/main/java/com/example/MainActivity.kt
