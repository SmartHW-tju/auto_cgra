from rsat.mapping.AdgAttr import SWAttrSet, SWAdgAttrElem


sw_name = "SW1"

sw_adg = {}
sw_adg[sw_name] = SWAttrSet()

sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in3", "SW1.out2", 0, 12))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in4", "SW1.out2", 1, 12))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in3", "SW1.out4", 1, 16))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in3", "SW1.out4", 1, 25))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in2", "SW1.out4", 2, 13))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in0", "SW1.out0", 3, 1))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in0", "SW1.out4", 3, 1))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in0", "SW1.out1", 3, 1))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in3", "SW1.out3", 3, 6))
sw_adg[sw_name].addElem(SWAdgAttrElem("SW1.in4", "SW1.out4", 3, 14))
for item in sw_adg[sw_name].config_reg:
    print("\n---")
    for reg in item:
        print(reg)
    print("---\n")