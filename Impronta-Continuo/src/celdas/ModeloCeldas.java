package celdas;

import java.util.ArrayList;
import java.util.Arrays;

import com.vividsolutions.jts.geom.Coordinate;
import com.vividsolutions.jts.geom.Geometry;
import com.vividsolutions.jts.geom.Polygon;

import ilog.concert.IloException;
import ilog.concert.IloNumExpr;
import ilog.concert.IloNumVar;
import ilog.cplex.IloCplex;

import impronta.Instancia;
import impronta.Pad;
import impronta.RepresentacionLineal;
import impronta.Restriccion;
import impronta.Semilla;
import impronta.Solucion;

public class ModeloCeldas
{
	private Instancia _instancia;
	private RepresentacionLineal _perimetro;
	private RepresentacionLineal[] _restriccion;
	
	private Semilla _semilla;
	private int _restricciones;
	private int _maxRestriccion;
	private double M;
	
	private ArrayList<Double> _left;
	private ArrayList<Double> _top;
	private int _cols;
	private int _rows;
	
	private IloCplex _cplex;
	private IloNumVar[][] x;
	private IloNumVar[][] y;
	private IloNumVar[][] w;
	private IloNumVar[][] zt;
	private IloNumVar[][] zb;
	private IloNumVar[][][][] s;
	
	private double _tiempoMaximo = 3600;
	private String _status;
	private double _objValue;
	private double _gap;
	private int _nodes;
	
	public ModeloCeldas(Instancia instancia)
	{
		if( instancia.getSemillas().size() != 1 )
			throw new RuntimeException("ModeloCeldas solamente soporta una semilla!");

		// Inicializa los datos
		_instancia = instancia;
		_semilla = _instancia.getSemillas().get(0);
		_restricciones = instancia.getRestricciones().size();
		_restriccion = new RepresentacionLineal[_restricciones];

		// Representación lineal de la región y las restricciones
		if( instancia.getRegion().getGeometry() instanceof Polygon )
			_perimetro = new RepresentacionLineal(instancia.getRegion().getGeometry());
		
		for(int i=0; i<_restricciones; ++i)
			_restriccion[i] = new RepresentacionLineal(instancia.getRestricciones().get(i).getPolygon());
			
		M = Math.max(maxx()-minx(), maxy()-miny());
		_maxRestriccion = maxRestriccion();
		
		// Inicializa las celdas
		double x = instancia.getRegion().minx();
		double maxx = instancia.getRegion().maxx();
		double y = instancia.getRegion().miny();
		double maxy = instancia.getRegion().maxy();
		
		_left = new ArrayList<Double>();
		_top = new ArrayList<Double>();
		_left.add(x);
		_top.add(y);
		
		while( x <= maxx )
		{
			x += _semilla.getLargo();
			_left.add(x);
		}

		while( y <= maxy )
		{
			y += _semilla.getAncho();
			_top.add(y);
		}
		
		_cols = _left.size()-1;
		_rows = _top.size()-1;
	}
	
	public Solucion resolver()
	{
		Solucion ret = null;
		
		try
		{
			crearSolver();
			generarVariables();
			generarObjetivo();
			generarRestricciones();
			ret = tomarSolucion();
		}
		catch(Exception e)
		{
			e.printStackTrace();
		}
		
		return ret;
	}
	
	public void crearSolver() throws IloException
	{
		_cplex = new IloCplex();
		_cplex.setParam(IloCplex.IntParam.TimeLimit, _tiempoMaximo);
	}

	public void generarVariables() throws IloException
	{
		x = new IloNumVar[_rows][_cols];
		y = new IloNumVar[_rows][_cols];
		w = new IloNumVar[_rows][_cols];
		zt = new IloNumVar[_rows][_cols];
		zb = new IloNumVar[_rows][_cols];
		s = new IloNumVar[_rows][_cols][_restricciones][_maxRestriccion];
		
		for(int i=0; i<_rows; ++i)
		for(int j=0; j<_cols; ++j) if( celdaFactible(i,j) )
		{
			x[i][j] = _cplex.numVar(_left.get(j), _left.get(j+1), "x" + i + "_" + j);
			y[i][j] = _cplex.numVar(_top.get(i), _top.get(i+1), "y" + i + "_" + j);
			w[i][j] = _cplex.boolVar("w" + i + "_" + j);
			
			if( celdaFactible(i-1, j+1))
				zt[i][j] = _cplex.boolVar("zt" + i + "_" + j);
		
			if( celdaFactible(i+1, j+1))
				zb[i][j] = _cplex.boolVar("zb" + i + "_" + j);

			for(int t=0; t<_restricciones; ++t) if( celdaIntersecaRestriccion(i, j, t) == true )
			for(int k=0; k<_restriccion[j].restricciones(); ++k)
				s[i][j][t][k] = _cplex.boolVar("s" + i + "_" + j + "_" + t + "_" + k);
		}
	}
	
	private boolean celdaFactible(int i, int j)
	{
		if( i < 0 || i >= _rows || j >= _cols )
			return false;
		
		Polygon celda = this.getCell(i, j);
		Geometry restante = celda.intersection(_instancia.getRegion().getGeometry());
		
		for(Restriccion restriccion: _instancia.getRestricciones())
			restante = restante.difference(restriccion.getPolygon());
		
		return !restante.isEmpty();
		
//		System.out.println("cf" + i + " " + j + " " + _rows + " " + _cols + " " + _left.size() + " " + _top.size());
//		return _instancia.getRegion().contiene(new Coordinate(_left.get(j), _top.get(i))) ||
//				_instancia.getRegion().contiene(new Coordinate(_left.get(j+1), _top.get(i))) ||
//				_instancia.getRegion().contiene(new Coordinate(_left.get(j), _top.get(i+1))) ||
//				_instancia.getRegion().contiene(new Coordinate(_left.get(j+1), _top.get(i+1)));
	}
	
	private boolean celdaIntersecaRestriccion(int i, int j, int t)
	{
		return this.getCell(i, j).intersects(_instancia.getRestricciones().get(t).getPolygon());
	}
	
	public void generarObjetivo() throws IloException
	{
		IloNumExpr obj = _cplex.linearIntExpr();
		
		for(int i=0; i<_rows; ++i)
		for(int j=0; j<_cols; ++j) if( w[i][j] != null )
			obj = _cplex.sum(obj, w[i][j]);
		
		_cplex.addMaximize(obj);
	}
	
	public void generarRestricciones() throws IloException
	{
		// Pads dentro del perimetro
		for(int i=0; i<_rows; ++i)
		for(int j=0; j<_cols; ++j) if( w[i][j] != null )
		for(int k=0; k<_perimetro.restricciones(); ++k)
		{
			RepresentacionLineal.Restriccion restriccion = _perimetro.get(k);
			
			agregarInterno(restriccion, i, j, +1, +1);
			agregarInterno(restriccion, i, j, +1, -1);
			agregarInterno(restriccion, i, j, -1, +1);
			agregarInterno(restriccion, i, j, -1, -1);
		}

		// Liga las variables
		for(int i=0; i<_rows-1; ++i)
		for(int j=0; j<_cols; ++j) if( w[i][j] != null )
		{
			if( j+1 < _cols && w[i][j+1] != null )
				agregarNonOverlappingDerecha(i, j);

			if( i+1 < _rows && w[i+1][j] != null )
				agregarNonOverlappingAbajo(i, j);
			
			if( zt[i][j] != null && j > 0 )
				agregarDefZt(i, j);

			if( zb[i][j] != null && j+1 < _cols )
				agregarDefZb(i, j);
		}
		
		// Definicion de las variables s
		for(int i=0; i<_rows; ++i)
		for(int j=0; j<_cols; ++j) if( w[i][j] != null )
		for(int t=0; t<_restricciones; ++t) if( s[i][j][t][0] != null )
		for(int k=0; k<_restriccion[t].restricciones(); ++k)
			agregarDefs(i, j, t, k);
		
		// Se viola al menos una restriccion de cada restriccion
		for(int i=0; i<_rows; ++i)
		for(int j=0; j<_cols; ++j) if( w[i][j] != null )
		for(int t=0; t<_restricciones; ++t) if( s[i][j][t][0] != null )
			agregarViolacion(i, j, t);
	}

	private void agregarInterno(RepresentacionLineal.Restriccion restriccion, int i, int j, int sgx, int sgy) throws IloException
	{
		IloNumExpr lhs = _cplex.linearNumExpr(); 
		
		lhs = _cplex.sum(lhs, _cplex.prod(restriccion.ax, x[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(restriccion.ay, y[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(sgx * restriccion.ax * _semilla.getLargo() / 2 + sgy * restriccion.ay * _semilla.getAncho() / 2, w[i][j]));
		
		_cplex.addLe(lhs, restriccion.b);
	}
	
	private void agregarNonOverlappingDerecha(int i, int j) throws IloException
	{
		// El pad (i,j) está a la izquierda del pad (i,j+1)
		IloNumExpr lhs = _cplex.linearNumExpr();
		
		lhs = _cplex.sum(lhs, _cplex.prod(1, x[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(-1, x[i][j+1]));
		lhs = _cplex.sum(lhs, _cplex.prod(_semilla.getLargo()/2, w[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(-_semilla.getLargo()/2, w[i][j+1]));

		_cplex.addLe(lhs, 0);
	}
	
	private void agregarNonOverlappingAbajo(int i, int j) throws IloException
	{
		// El pad (i,j) está arriba del pad (i+1,j)
		IloNumExpr lhs = _cplex.linearNumExpr();
		
		lhs = _cplex.sum(lhs, _cplex.prod(1, y[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(-1, y[i+1][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(_semilla.getAncho()/2, w[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(-_semilla.getAncho()/2, w[i+1][j]));

		_cplex.addLe(lhs, 0);
	}

	private void agregarDefZt(int i, int j) throws IloException
	{
		if( w[i+1][j-1] == null )
			return;
		
		// El pad (i+1,j-1) está arriba del pad (i,j) si zt(i,j) = 1
		IloNumExpr lhs1 = _cplex.linearNumExpr();
		
		lhs1 = _cplex.sum(lhs1, _cplex.prod(1, y[i+1][j-1]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(-1, y[i][j]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(_semilla.getAncho()/2, w[i+1][j-1]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(-_semilla.getAncho()/2, w[i][j]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(M, zt[i][j]));

		_cplex.addLe(lhs1, M);

		// El pad (i+1,j-1) está a la derecha del pad (i,j) si zt(i,j) = 1
		IloNumExpr lhs2 = _cplex.linearNumExpr();
		
		lhs2 = _cplex.sum(lhs2, _cplex.prod(1, x[i][j]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-1, x[i+1][j-1]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(_semilla.getLargo()/2, w[i][j]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-_semilla.getLargo()/2, w[i+1][j-1]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-M, zt[i][j]));

		_cplex.addLe(lhs2, 0);
	}
	
	private void agregarDefZb(int i, int j) throws IloException
	{
		if( w[i+1][j+1] == null )
			return;
		
		// El pad (i,j) está arriba del pad (i+1,j+1) si zb(i,j) = 1
		IloNumExpr lhs1 = _cplex.linearNumExpr();
		
		lhs1 = _cplex.sum(lhs1, _cplex.prod(1, y[i][j]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(-1, y[i+1][j+1]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(_semilla.getAncho()/2, w[i][j]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(-_semilla.getAncho()/2, w[i+1][j+1]));
		lhs1 = _cplex.sum(lhs1, _cplex.prod(M, zb[i][j]));

		// El pad (i,j) está a la derecha del pad (i+1,j+1) si zt(i,j) = 1
		IloNumExpr lhs2 = _cplex.linearNumExpr();
		
		lhs2 = _cplex.sum(lhs2, _cplex.prod(1, x[i][j]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-1, x[i+1][j+1]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(_semilla.getLargo()/2, w[i][j]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-_semilla.getLargo()/2, w[i+1][j+1]));
		lhs2 = _cplex.sum(lhs2, _cplex.prod(-M, zb[i][j]));

		_cplex.addLe(lhs2, 0);
	}
	
	private void agregarDefs(int i, int j, int t, int k) throws IloException
	{
		IloNumExpr lhs = _cplex.linearNumExpr();
		RepresentacionLineal.Restriccion restriccion = _restriccion[t].get(k);
		
		lhs = _cplex.sum(lhs, _cplex.prod(restriccion.ax, x[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(restriccion.ay, y[i][j]));
		lhs = _cplex.sum(lhs, _cplex.prod(-100*M, s[i][j][t][k]));
		
		_cplex.addGe(lhs, restriccion.b - 100*M, "ds" + i + "_" + j + "_" + k + "_" + t);
	}
	
	private void agregarViolacion(int i, int j, int t) throws IloException
	{
		IloNumExpr lhs = _cplex.linearNumExpr();

		for(int k=0; k<_restriccion[t].restricciones(); ++k)
			lhs = _cplex.sum(lhs, s[i][j][t][k]);
		
		_cplex.addGe(lhs, 1, "v" + i + "_" + j + "_" + t);
	}
	
	private Solucion tomarSolucion() throws IloException
	{
		Solucion ret = null;
		
		if( _cplex.solve() )
		{
			ret = new Solucion(_instancia);
			
			for(int i=0; i<_rows; ++i)
			for(int j=0; j<_cols; ++j) if( w[i][j] != null && _cplex.getValue(w[i][j]) > 0.9 )
				ret.agregarPad(Pad.rigido(_instancia, _semilla, new Coordinate(_cplex.getValue(x[i][j]), _cplex.getValue(y[i][j]))));

			_status = _cplex.getStatus().toString();
			_objValue = _cplex.getObjValue();
			_gap = _cplex.getMIPRelativeGap();
			_nodes = _cplex.getNnodes();
		}
		
		return ret;
	}

	public double maxx()
	{
		return _perimetro.maxx();
	}
	public double minx()
	{
		return _perimetro.minx();
	}
	public double maxy()
	{
		return _perimetro.maxy();
	}
	public double miny()
	{
		return _perimetro.miny();
	}
	public int maxRestriccion()
	{
		return Arrays.stream(_restriccion).mapToInt(r -> r.restricciones()).max().orElse(0);
	}

	public void setTiempoMaximo(double tiempo)
	{
		_tiempoMaximo = tiempo;
	}

	public String getStatus()
	{
		return _status;
	}

	public double getObjValue()
	{
		return _objValue;
	}

	public double getGap()
	{
		return _gap;
	}

	public int getNodes()
	{
		return _nodes;
	}
	
	public int getRows()
	{
		return _rows;
	}
	
	public int getColumns()
	{
		return _cols;
	}
	
	public Polygon getCell(int i, int j)
	{
		Coordinate[] coords = { new Coordinate(_left.get(j), _top.get(i)), 
								new Coordinate(_left.get(j+1), _top.get(i)),
								new Coordinate(_left.get(j+1), _top.get(i+1)),
								new Coordinate(_left.get(j), _top.get(i+1)),
								new Coordinate(_left.get(j), _top.get(i)) };
		
		return _instancia.getFactory().createPolygon(coords);
	}
}
