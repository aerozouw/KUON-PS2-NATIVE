# EXPERIMENTAL: kuon.exe's memory every 5 s, with the last frame its log names. memwatch.ps1 OUT LOG
param($out,$log)
"time private_MB working_MB gpu_dedicated_MB gpu_shared_MB frame" | Out-File $out -Encoding ascii
$t=0; $seen=$false
while($t -lt 260){
  $p=Get-Process kuon -ErrorAction SilentlyContinue | Select-Object -First 1
  if($p){ $seen=$true; $id=$p.Id
    $c=(Get-Counter "\GPU Process Memory(pid_${id}_*)\Dedicated Usage","\GPU Process Memory(pid_${id}_*)\Shared Usage" -ErrorAction SilentlyContinue).CounterSamples
    $d=($c|?{$_.Path -like '*dedicated*'}|measure CookedValue -Sum).Sum/1MB; $s=($c|?{$_.Path -like '*shared*'}|measure CookedValue -Sum).Sum/1MB
    $f=(Get-Content $log -Tail 40 -ErrorAction SilentlyContinue|sls 'gpu. frame (\d+): (\d+) draws.* (\d+) textures'|select -Last 1)
    "{0} {1:n0} {2:n0} {3:n0} {4:n0} {5}" -f $t,($p.PrivateMemorySize64/1MB),($p.WorkingSet64/1MB),$d,$s,$f | Out-File $out -Append -Encoding ascii
  } elseif($seen){break}
  Start-Sleep 5; $t+=5 }
