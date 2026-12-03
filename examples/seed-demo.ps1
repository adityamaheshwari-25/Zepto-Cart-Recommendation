param([string]$BaseUrl = 'http://127.0.0.1:8087')
$ErrorActionPreference = 'Stop'
$storeUrl = "$BaseUrl/api/stores/demo"

function Add-Product($sku, $name, $category, $pricePaise) {
    $body = @{name=$name; category=$category; pricePaise=$pricePaise; inStock=$true; offerEligible=$true}
    Invoke-RestMethod -Method Put -Uri "$storeUrl/products/$sku" -ContentType 'application/json' -Body ($body | ConvertTo-Json) | Out-Null
}

function Add-Order($orderId, $shopper, $daysAgo, [string[]]$skus, [string[]]$checkoutSkus) {
    $items = foreach ($sku in $skus) {
        @{sku=$sku; quantity=1; addedAtCheckout=($sku -in $checkoutSkus)}
    }
    $body = @{shopperId=$shopper; completedAt=[DateTime]::UtcNow.AddDays(-$daysAgo).ToString('o'); items=@($items)}
    Invoke-RestMethod -Method Put -Uri "$storeUrl/orders/$orderId" -ContentType 'application/json' -Body ($body | ConvertTo-Json -Depth 4) | Out-Null
}

Add-Product pasta 'Pasta' Pantry 10000
Add-Product milk 'Milk' Dairy 5000
Add-Product sauce 'Tomato sauce' Pantry 13500
Add-Product yoghurt 'Plain yoghurt' Dairy 6000
Add-Product bread 'Whole wheat bread' Bakery 4500
Add-Product rice 'Rice' Pantry 41200

Add-Order o1 alex 42 @('pasta','sauce') @()
Add-Order o2 alex 28 @('pasta','sauce') @()
Add-Order o3 alex 14 @('pasta','sauce','yoghurt') @('yoghurt')
Add-Order o4 alex 21 @('milk','yoghurt') @('yoghurt')
Add-Order o5 alex 7 @('milk','yoghurt') @('yoghurt')
Add-Order o6 alex 31 @('rice') @()
Add-Order o7 alex 1 @('rice') @()
Add-Order o8 blair 9 @('milk','bread') @('bread')
Add-Order o9 casey 3 @('milk','bread') @()

foreach ($gap in 5900, 41200) {
    $body = @{shopperId='alex'; basketSkus=@('pasta','milk'); gapPaise=$gap; limit=3}
    $shelf = Invoke-RestMethod -Method Post -Uri "$storeUrl/recommendations" -ContentType 'application/json' -Body ($body | ConvertTo-Json)
    Write-Output "Gap $gap paise"
    $shelf.recommendations | Format-Table sku,pricePaise,remainingPaise,signals
}
