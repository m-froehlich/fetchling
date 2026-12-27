# SPDX-License-Identifier: GPL-3.0-or-later
# Creates the signing key of Fetchling once: release.keystore and keystore.properties in the project folder. Git ignores both.
param(
    [string] $Folder = (Split-Path $PSScriptRoot),
    [string] $Keytool = 'C:\eclipse\java\jdk-21\bin\keytool.exe',
    [SecureString] $Password
)

$ErrorActionPreference = 'Stop'

function Get-PlainText( [SecureString] $Text )
{
    return [Runtime.InteropServices.Marshal]::PtrToStringBSTR( [Runtime.InteropServices.Marshal]::SecureStringToBSTR( $Text ) )
}

$keystore = Join-Path $Folder 'release.keystore'
$properties = Join-Path $Folder 'keystore.properties'
if ( ( Test-Path $keystore ) -or ( Test-Path $properties ) )
{
    Write-Host 'There is a key already. Nothing was changed, as it cannot be replaced.'
    exit 1
}
if ( -not $Password )
{
    $Password = Read-Host 'New password (at least 12 letters and digits)' -AsSecureString
    $repeated = Read-Host 'Repeat it' -AsSecureString
    if ( ( Get-PlainText $Password ) -cne ( Get-PlainText $repeated ) )
    {
        Write-Host 'The passwords differ. Nothing was changed.'
        exit 1
    }
}
$plain = Get-PlainText $Password
if ( $plain -notmatch '^[A-Za-z0-9]{12,}$' )
{
    Write-Host 'Please use at least 12 characters, only A-Z, a-z and 0-9. Nothing was changed.'
    exit 1
}

# keytool reads the password from the environment, so that it does not appear in the list of processes.
$env:FETCHLING_KEY_PASSWORD = $plain
try
{
    & $Keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias fetchling -keyalg RSA -keysize 4096 -validity 36500 -dname 'CN=Froehlich Media' -storepass:env FETCHLING_KEY_PASSWORD -keypass:env FETCHLING_KEY_PASSWORD
    if ( $LASTEXITCODE -ne 0 )
    {
        Write-Host 'keytool failed.'
        exit 1
    }
}
finally
{
    Remove-Item Env:FETCHLING_KEY_PASSWORD
}
[IO.File]::WriteAllText( $properties, "storeFile=release.keystore`nstorePassword=$plain`nkeyAlias=fetchling`nkeyPassword=$plain`n" )
Write-Host "Created $keystore and $properties."
Write-Host 'Now store both files and the password in a safe place outside this computer.'
