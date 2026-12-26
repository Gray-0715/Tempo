; Tempo — install-folder override.
;
; electron-builder derives the per-user folder from the sanitized npm package
; name ("tempo-desktop"). The customInit hook runs after initMultiUser has set
; $INSTDIR (see app-builder-lib/templates/nsis/installer.nsi), so this override
; is authoritative: the app installs to %LOCALAPPDATA%\Programs\Tempo.
!macro customInit
  StrCpy $INSTDIR "$LOCALAPPDATA\Programs\Tempo"
!macroend
