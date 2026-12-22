BATTERY_CAPACITY_KWH = 16.0
ETA_CH = 0.96
ETA_DIS = 0.92
# Nominal PV DC -> AC conversion (MPPT + inverter bridge). The inverter does
# not expose a separate efficiency for the PV path, so this constant keeps
# the AC-side house balance consistent with the battery AC conversion.
ETA_PV = 0.97

# Below one full battery capacity of charge, a 1% SOC step moves the result by
# several points, so no efficiency is reported.
MIN_EFFICIENCY_CHARGE_KWH = BATTERY_CAPACITY_KWH

# grid_battery_charge_* / battery_from_grid_* come from a heuristic energy-flow
# model (power snapshots + SOC pool), not from a dedicated meter counter.
ENERGY_FLOW_ESTIMATE_NOTE = (
    "grid_battery_charge_* oraz battery_from_grid_* są szacunkami "
    "heurystycznymi (model przepływu energii), a nie pomiarem licznika."
)


def _num(value):
    try:
        return float(value or 0.0)
    except (TypeError, ValueError):
        return 0.0


def battery_period_metrics(records, soc_start=None, soc_end=None,
                           capacity_kwh=BATTERY_CAPACITY_KWH):
    """Single source of truth for battery accounting over a period.

    Flow inputs are the inverter's DC-side battery counters
    (battery_charge_kwh / battery_discharge_kwh). SOC is stored in percent
    and spans the full nominal capacity (verified against telemetry: a
    100% SOC swing matches ~16 kWh of DC energy), so the stock change is
    delta_soc_kwh = (soc_end - soc_start) / 100 * capacity_kwh.

    DC losses follow the stock-flow balance:
        losses_dc = E_charge_dc - E_discharge_dc - delta_soc_kwh
    The measured figure is the DC efficiency:
        eta_dc = (E_discharge_dc + delta_soc_kwh) / E_charge_dc
    The AC-to-AC efficiency is an estimate (at most ETA_CH * ETA_DIS): it rebuilds both AC sides via ETA_CH / ETA_DIS:
        eta = (E_discharge_dc * ETA_DIS + delta_soc_kwh * ETA_DIS)
              / (E_charge_dc / ETA_CH)

    When boundary SOC is missing the SOC term is skipped and the
    soc_corrected flag is returned as False so callers can surface it.
    """
    e_in_dc = 0.0
    e_out_dc = 0.0
    for r in records:
        e_in_dc += _num(getattr(r, "battery_charge_kwh", 0.0))
        e_out_dc += _num(getattr(r, "battery_discharge_kwh", 0.0))

    soc_corrected = soc_start is not None and soc_end is not None
    if soc_corrected:
        delta_soc_kwh = (_num(soc_end) - _num(soc_start)) / 100.0 * capacity_kwh
        losses_dc = e_in_dc - e_out_dc - delta_soc_kwh
    else:
        delta_soc_kwh = None
        losses_dc = e_in_dc - e_out_dc

    dc_eff = None
    eff = None
    if e_in_dc >= MIN_EFFICIENCY_CHARGE_KWH:
        dc_eff = round((e_out_dc + (delta_soc_kwh or 0.0)) / e_in_dc * 100.0, 1)
        e_in_ac = e_in_dc / ETA_CH
        e_out_ac = e_out_dc * ETA_DIS
        if soc_corrected:
            e_out_ac += delta_soc_kwh * ETA_DIS
        eff = round((e_out_ac / e_in_ac) * 100.0, 1)

    return {
        "battery_charge_kwh": e_in_dc,
        "battery_discharge_kwh": e_out_dc,
        "battery_delta_soc_kwh": round(delta_soc_kwh, 2) if delta_soc_kwh is not None else None,
        "battery_losses_kwh": round(max(0.0, losses_dc), 2),
        # Not clamped: values outside 0-100% expose measurement/SOC gaps instead of hiding them.
        "battery_efficiency_pct": eff,
        "battery_dc_efficiency_pct": dc_eff,
        "battery_soc_corrected": soc_corrected,
    }


# A measured day outside this loss range means the register does not carry the
# inverter AC power, so the day falls back to the estimate.
PLAUSIBLE_LOSS_SHARE = (0.01, 0.5)


def inverter_input_and_loss_w(pv_w, battery_w, inverter_ac_w):
    """Energy entering the inverter and the part lost in it, from one sample.

    battery_w: + discharge, - charge; inverter_ac_w: + to AC side, - from AC side.
    """
    input_w = pv_w + max(battery_w, 0.0) + max(-inverter_ac_w, 0.0)
    return input_w, pv_w + battery_w - inverter_ac_w


def is_inverter_measured(record):
    energy_in = getattr(record, "inverter_input_kwh", None)
    loss = getattr(record, "inverter_loss_kwh", None)
    if not energy_in or loss is None:
        return False
    low, high = PLAUSIBLE_LOSS_SHARE
    return low <= loss / energy_in <= high


def inverter_day_kwh(record):
    """(input, loss) of one day: measured when available, otherwise estimated."""
    if is_inverter_measured(record):
        return record.inverter_input_kwh, record.inverter_loss_kwh
    pv = _num(getattr(record, "pv_kwh", 0.0))
    charge = _num(getattr(record, "battery_charge_kwh", 0.0))
    discharge = _num(getattr(record, "battery_discharge_kwh", 0.0))
    from_grid = (_num(getattr(record, "grid_battery_charge_t1_kwh", 0.0))
                 + _num(getattr(record, "grid_battery_charge_t2_kwh", 0.0)))
    loss = pv * (1 - ETA_PV) + discharge * (1 - ETA_DIS) + charge * (1 / ETA_CH - 1)
    return pv + discharge + from_grid, loss


def inverter_period_metrics(records):
    days = [inverter_day_kwh(r) for r in records]
    energy_in = sum(d[0] for d in days)
    loss = sum(d[1] for d in days)
    available = energy_in > 0.05
    return {
        "inverter_metrics_available": available,
        "inverter_input_kwh": round(energy_in, 2),
        "inverter_output_kwh": round(energy_in - loss, 2),
        "inverter_losses_kwh": round(loss, 2),
        "inverter_efficiency_pct": round((1 - loss / energy_in) * 100.0, 1) if available else 0.0,
        "inverter_days": len(days),
        "inverter_measured_days": sum(is_inverter_measured(r) for r in records),
    }


def house_consumption_ac_kwh(pv_kwh, battery_charge_kwh, battery_discharge_kwh,
                             grid_import_kwh, grid_export_kwh):
    """House consumption on the AC side rebuilt from measured energy counters.

    Inverter register 653 (`house_power`) is derived firmware-side as
    pv + battery + grid, mixing DC and AC flows without conversion losses.
    Rebuild the AC-side load from the separate counters instead:
        pv * ETA_PV + discharge * ETA_DIS - charge / ETA_CH
        + grid_import - grid_export
    """
    value = (
        _num(pv_kwh) * ETA_PV
        + _num(battery_discharge_kwh) * ETA_DIS
        - _num(battery_charge_kwh) / ETA_CH
        + _num(grid_import_kwh)
        - _num(grid_export_kwh)
    )
    return max(0.0, value)


def calculate_energy_flow(power_data, soc, elapsed_seconds, grid_charge_pool_kwh):
    # Power is in W; 1 W sustained for 1 hour is 1 Wh = 0.001 kWh.
    kwh_per_watt = max(0.0, _num(elapsed_seconds)) / 3_600_000.0
    result = {
        "grid_battery_charge_ac_kwh": 0.0,
        "grid_battery_charge_dc_kwh": 0.0,
        "battery_from_grid_ac_kwh": 0.0,
        "grid_charge_pool_kwh": max(0.0, _num(grid_charge_pool_kwh)),
    }
    if kwh_per_watt <= 0:
        return result

    pv_w = max(0.0, _num(power_data.get("pv1_power")) + _num(power_data.get("pv2_power")))
    house_w = max(0.0, _num(power_data.get("house_power")))
    grid_w = max(0.0, _num(power_data.get("grid_power")))
    bat_w = _num(power_data.get("battery_power"))

    charge_w_dc = max(0.0, -bat_w)
    discharge_w_dc = max(0.0, bat_w)
    charge_dc = charge_w_dc * kwh_per_watt
    discharge_dc = discharge_w_dc * kwh_per_watt
    stored_dc = max(0.0, _num(soc) / 100.0 * BATTERY_CAPACITY_KWH)

    pool = min(result["grid_charge_pool_kwh"], stored_dc)

    if charge_dc > 0:
        charge_ac_w = charge_w_dc / ETA_CH
        house_from_grid_w = max(0.0, house_w - pv_w)
        pv_surplus_w = max(0.0, pv_w - house_w)
        grid_available_w = max(0.0, grid_w - house_from_grid_w)
        grid_needed_w = max(0.0, charge_ac_w - pv_surplus_w)
        grid_charge_ac = min(grid_available_w, grid_needed_w) * kwh_per_watt
        grid_charge_dc = grid_charge_ac * ETA_CH
        result["grid_battery_charge_ac_kwh"] = grid_charge_ac
        result["grid_battery_charge_dc_kwh"] = grid_charge_dc
        pool += grid_charge_dc

    if discharge_dc > 0 and stored_dc > 0:
        grid_share = min(1.0, pool / stored_dc)
        battery_from_grid_dc = discharge_dc * grid_share
        result["battery_from_grid_ac_kwh"] = battery_from_grid_dc * ETA_DIS
        pool = max(0.0, pool - battery_from_grid_dc)

    modeled_stored_dc = max(0.0, stored_dc + charge_dc - discharge_dc)
    result["grid_charge_pool_kwh"] = min(pool, modeled_stored_dc)
    return result
